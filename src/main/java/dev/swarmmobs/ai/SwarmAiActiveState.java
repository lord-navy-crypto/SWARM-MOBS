package dev.swarmmobs.ai;

import java.util.HashMap;
import java.util.Map;

/**
 * Dimension-scoped bounded high-level AI strategy overlays.
 *
 * Each dimension receives only decisions derived from its own observations.
 * Plans contain sanitized aggregate multipliers, never coordinates or
 * per-agent actions, and expire automatically.
 */
public final class SwarmAiActiveState {
    private static final SwarmStrategyDecision BASELINE =
            SwarmStrategyDecision.baseline(
                    "deterministic-active-baseline",
                    "No active AI strategy; deterministic multipliers are in force."
            );

    private static final Map<String, State> STATES = new HashMap<>();

    public static synchronized void consider(
            String dimensionId,
            SwarmStrategyDecision decision,
            long gameTick,
            int ttlTicks,
            int minHoldTicks
    ) {
        stateFor(dimensionId).consider(decision, gameTick, ttlTicks, minHoldTicks);
    }

    public static synchronized Snapshot snapshot(String dimensionId, long gameTick) {
        State state = STATES.get(requireDimensionId(dimensionId));
        return state == null ? inactiveSnapshot() : state.snapshot(gameTick);
    }

    /** Clear only one dimension's active overlay. */
    public static synchronized void clear(String dimensionId) {
        STATES.remove(requireDimensionId(dimensionId));
    }

    /** Clear every dimension, for global config changes and server shutdown. */
    public static synchronized void clear() {
        STATES.clear();
    }

    private static State stateFor(String dimensionId) {
        return STATES.computeIfAbsent(requireDimensionId(dimensionId), ignored -> new State());
    }

    private static String requireDimensionId(String dimensionId) {
        if (dimensionId == null || dimensionId.isBlank()) {
            throw new IllegalArgumentException("dimensionId must not be blank");
        }
        return dimensionId;
    }

    private static Snapshot inactiveSnapshot() {
        return new Snapshot(
                false,
                BASELINE,
                Long.MIN_VALUE,
                Long.MIN_VALUE,
                null,
                Long.MIN_VALUE,
                SwarmCognitivePlan.inactive()
        );
    }

    private static final class State {
        private SwarmStrategyDecision activeDecision = BASELINE;
        private SwarmCognitivePlan activePlan = SwarmCognitivePlan.inactive();
        private boolean active;
        private long activatedTick = Long.MIN_VALUE;
        private long expiresTick = Long.MIN_VALUE;
        private SwarmStrategyDecision pendingDecision;
        private long pendingEligibleTick = Long.MIN_VALUE;
        private int pendingTtlTicks;

        void consider(
                SwarmStrategyDecision decision,
                long gameTick,
                int ttlTicks,
                int minHoldTicks
        ) {
            SwarmStrategyDecision next = decision == null ? BASELINE : decision.sanitized();

            if (next.providerId().startsWith("deterministic")) {
                return;
            }
            if (next.mode() == SwarmStrategyDecision.Mode.BASELINE) {
                clear();
                return;
            }

            int ttl = Math.max(1, ttlTicks);
            int hold = Math.max(0, minHoldTicks);

            expireIfNeeded(gameTick);
            promotePendingIfEligible(gameTick);

            if (!active) {
                activate(next, gameTick, ttl);
                return;
            }

            if (activeDecision.mode() == next.mode()) {
                activate(next, gameTick, ttl);
                pendingDecision = null;
                pendingEligibleTick = Long.MIN_VALUE;
                pendingTtlTicks = 0;
                return;
            }

            long eligibleTick = activatedTick + hold;
            if (gameTick >= eligibleTick) {
                activate(next, gameTick, ttl);
                pendingDecision = null;
                pendingEligibleTick = Long.MIN_VALUE;
                pendingTtlTicks = 0;
                return;
            }

            pendingDecision = next;
            pendingEligibleTick = eligibleTick;
            pendingTtlTicks = ttl;
        }

        Snapshot snapshot(long gameTick) {
            expireIfNeeded(gameTick);
            promotePendingIfEligible(gameTick);

            return new Snapshot(
                    active,
                    active ? activeDecision : BASELINE,
                    activatedTick,
                    expiresTick,
                    pendingDecision,
                    pendingEligibleTick,
                    active ? activePlan : SwarmCognitivePlan.inactive()
            );
        }

        void clear() {
            active = false;
            activeDecision = BASELINE;
            activePlan = SwarmCognitivePlan.inactive();
            activatedTick = Long.MIN_VALUE;
            expiresTick = Long.MIN_VALUE;
            pendingDecision = null;
            pendingEligibleTick = Long.MIN_VALUE;
            pendingTtlTicks = 0;
        }

        private void expireIfNeeded(long gameTick) {
            if (active && expiresTick != Long.MIN_VALUE && gameTick >= expiresTick) {
                clear();
            }
        }

        private void promotePendingIfEligible(long gameTick) {
            if (!active || pendingDecision == null || gameTick < pendingEligibleTick) {
                return;
            }

            SwarmStrategyDecision next = pendingDecision;
            int ttl = Math.max(1, pendingTtlTicks);
            pendingDecision = null;
            pendingEligibleTick = Long.MIN_VALUE;
            pendingTtlTicks = 0;
            activate(next, gameTick, ttl);
        }

        private void activate(
                SwarmStrategyDecision decision,
                long gameTick,
                int ttlTicks
        ) {
            active = true;
            activeDecision = decision.sanitized();
            activePlan = SwarmCognitiveDirector.createPlan(activeDecision, gameTick, ttlTicks);
            activatedTick = gameTick;
            expiresTick = activePlan.expiresAtTick();
        }
    }

    public record Snapshot(
            boolean active,
            SwarmStrategyDecision decision,
            long activatedTick,
            long expiresTick,
            SwarmStrategyDecision pendingDecision,
            long pendingEligibleTick,
            SwarmCognitivePlan plan
    ) {
        public double formationRadiusMultiplier() {
            return active ? decision.formationRadiusMultiplier() : 1.0;
        }

        public double separationMultiplier() {
            return active ? decision.separationMultiplier() : 1.0;
        }

        public double cohesionMultiplier() {
            return active ? decision.cohesionMultiplier() : 1.0;
        }

        public double searchRadiusMultiplier() {
            return active ? decision.searchRadiusMultiplier() : 1.0;
        }
    }

    private SwarmAiActiveState() {}
}
