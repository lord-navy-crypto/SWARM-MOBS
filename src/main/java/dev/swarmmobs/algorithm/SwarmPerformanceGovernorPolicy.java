package dev.swarmmobs.algorithm;

/**
 * Pure, deterministic operating-mode policy for optional swarm work.
 *
 * This policy deliberately does not inspect Minecraft world state. A server
 * runtime adapter supplies sampled timings and applies the returned budget
 * scale on the logical server thread. Immediate vanilla combat/safety behavior
 * must never be gated by this policy.
 */
public final class SwarmPerformanceGovernorPolicy {
    public enum Mode { NORMAL, CONSTRAINED, CRITICAL }

    public record Sample(double serverP95Ms, double swarmP95Ms,
                         int activeAgents, double deferredFraction) {
        public Sample {
            if (!Double.isFinite(serverP95Ms) || serverP95Ms < 0
                    || !Double.isFinite(swarmP95Ms) || swarmP95Ms < 0
                    || activeAgents < 0
                    || !Double.isFinite(deferredFraction)
                    || deferredFraction < 0 || deferredFraction > 1) {
                throw new IllegalArgumentException("Invalid performance sample");
            }
        }
    }

    public record Decision(Mode mode, double optionalWorkScale,
                           boolean learningEnabled,
                           boolean visualizationEnabled,
                           String reason) {}

    private static final int PRESSURE_SAMPLES_TO_CONSTRAIN = 5;
    private static final int PRESSURE_SAMPLES_TO_CRITICAL = 3;
    private static final int RECOVERY_SAMPLES = 100;

    private Mode mode = Mode.NORMAL;
    private int pressureSamples;
    private int criticalSamples;
    private int recoverySamples;

    public Decision update(Sample sample) {
        if (sample == null) throw new IllegalArgumentException("sample is required");

        boolean critical = sample.serverP95Ms() >= 48.0
                || sample.swarmP95Ms() >= 10.0;
        boolean constrained = sample.serverP95Ms() >= 42.0
                || sample.swarmP95Ms() >= 5.0
                || sample.deferredFraction() >= 0.35;

        if (critical) {
            criticalSamples++;
            pressureSamples++;
            recoverySamples = 0;
            if (criticalSamples >= PRESSURE_SAMPLES_TO_CRITICAL) {
                mode = Mode.CRITICAL;
            } else if (mode == Mode.NORMAL
                    && pressureSamples >= PRESSURE_SAMPLES_TO_CONSTRAIN) {
                mode = Mode.CONSTRAINED;
            }
        } else if (constrained) {
            criticalSamples = 0;
            pressureSamples++;
            recoverySamples = 0;
            if (mode == Mode.NORMAL
                    && pressureSamples >= PRESSURE_SAMPLES_TO_CONSTRAIN) {
                mode = Mode.CONSTRAINED;
            }
        } else {
            pressureSamples = 0;
            criticalSamples = 0;
            if (mode != Mode.NORMAL) {
                recoverySamples++;
                if (recoverySamples >= RECOVERY_SAMPLES) {
                    mode = Mode.NORMAL;
                    recoverySamples = 0;
                }
            }
        }

        return decision(sample);
    }

    public Mode mode() {
        return mode;
    }

    public void reset() {
        mode = Mode.NORMAL;
        pressureSamples = 0;
        criticalSamples = 0;
        recoverySamples = 0;
    }

    private Decision decision(Sample sample) {
        return switch (mode) {
            case NORMAL -> new Decision(Mode.NORMAL, 1.0, true, true,
                    "within configured tick and swarm-work budgets");
            case CONSTRAINED -> new Decision(Mode.CONSTRAINED, 0.65, true, false,
                    reason(sample));
            case CRITICAL -> new Decision(Mode.CRITICAL, 0.25, false, false,
                    reason(sample));
        };
    }

    private static String reason(Sample sample) {
        if (sample.serverP95Ms() >= 48.0) return "server tick P95 pressure";
        if (sample.swarmP95Ms() >= 10.0) return "swarm handler P95 pressure";
        if (sample.serverP95Ms() >= 42.0) return "server tick budget pressure";
        if (sample.swarmP95Ms() >= 5.0) return "swarm handler budget pressure";
        return "optional work backlog pressure";
    }
    
    private SwarmPerformanceGovernorPolicy() {}
}
