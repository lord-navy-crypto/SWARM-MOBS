package dev.swarmmobs.algorithm;

/**
 * Throttles repeated local terrain probes while a navigation destination is
 * stable. Large destination changes bypass the timer so new routes are checked
 * immediately. This policy is pure and does not access Minecraft world state.
 */
public final class SwarmObstacleProbeCadencePolicy {
    public static final double DESTINATION_CHANGE_THRESHOLD_SQUARED = 1.0;

    public static boolean shouldProbe(
            long now,
            long lastProbeTick,
            double lastDestinationX,
            double lastDestinationZ,
            double destinationX,
            double destinationZ,
            int intervalTicks
    ) {
        if (now < 0 || !Double.isFinite(destinationX) || !Double.isFinite(destinationZ)) {
            return false;
        }
        if (lastProbeTick == Long.MIN_VALUE || now < lastProbeTick) {
            return true;
        }

        double dx = destinationX - lastDestinationX;
        double dz = destinationZ - lastDestinationZ;
        double shiftSquared = dx * dx + dz * dz;
        if (!Double.isFinite(shiftSquared)
                || shiftSquared >= DESTINATION_CHANGE_THRESHOLD_SQUARED) {
            return true;
        }

        return now - lastProbeTick >= Math.max(1, intervalTicks);
    }

    private SwarmObstacleProbeCadencePolicy() {}
}
