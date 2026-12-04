package dev.swarmmobs.algorithm;

/**
 * Suppresses redundant PathNavigation.moveTo calls while preserving bounded
 * retries when navigation has finished or the world changes around a mob.
 *
 * This policy is only for issuing movement commands; obstacle/recovery
 * planning and the vanilla combat handoff still run normally.
 */
public final class SwarmNavigationCommandPolicy {
    public static final int DONE_RETRY_TICKS = 8;
    public static final int ACTIVE_REFRESH_TICKS = 20;

    // An active path tolerates minor formation jitter; a completed path
    // still reacts to quarter-block shifts. Larger changes remain immediate.
    private static final double ACTIVE_TARGET_CHANGE_SQUARED = 0.5 * 0.5;
    private static final double DONE_TARGET_CHANGE_SQUARED = 0.25 * 0.25;
    // Coalesce moderate horizontal formation updates for a short interval
    // while a native path is still active. A large shift, vertical change,
    // or speed change still bypasses this guard.
    private static final double URGENT_TARGET_CHANGE_SQUARED = 1.25 * 1.25;
    private static final long ACTIVE_MODERATE_CHANGE_TICKS = 4;
    private static final double VERTICAL_CHANGE = 0.5;
    private static final double SPEED_CHANGE = 0.05;

    public enum Decision {
        INITIAL, TARGET_CHANGED, SPEED_CHANGED, RETRY_DONE, REFRESH_ACTIVE, SKIP
    }

    public static Decision evaluate(
            boolean commandIssued,
            boolean navigationDone,
            long tick,
            long lastCommandTick,
            double x,
            double y,
            double z,
            double speed,
            double lastX,
            double lastY,
            double lastZ,
            double lastSpeed
    ) {
        if (!commandIssued || tick < lastCommandTick) {
            return Decision.INITIAL;
        }
        double dx = x - lastX;
        double dz = z - lastZ;
        double targetChangeSquared = navigationDone
                ? DONE_TARGET_CHANGE_SQUARED : ACTIVE_TARGET_CHANGE_SQUARED;
        double horizontalShiftSquared = dx * dx + dz * dz;
        long elapsed = tick - lastCommandTick;
        if (Math.abs(y - lastY) > VERTICAL_CHANGE
                || horizontalShiftSquared > URGENT_TARGET_CHANGE_SQUARED
                || (horizontalShiftSquared > targetChangeSquared
                    && (navigationDone || elapsed >= ACTIVE_MODERATE_CHANGE_TICKS))) {
            return Decision.TARGET_CHANGED;
        }
        if (Math.abs(speed - lastSpeed) > SPEED_CHANGE) {
            return Decision.SPEED_CHANGED;
        }
        if (navigationDone && elapsed >= DONE_RETRY_TICKS) {
            return Decision.RETRY_DONE;
        }
        if (!navigationDone && elapsed >= ACTIVE_REFRESH_TICKS) {
            return Decision.REFRESH_ACTIVE;
        }
        return Decision.SKIP;
    }

    private SwarmNavigationCommandPolicy() {}
}
