package dev.swarmmobs.algorithm;

/**
 * Bounded local vertical waypoint selection for Minecraft's 3D navigation.
 * The caller validates collision, support, loaded-chunk state, and
 * PathNavigation reachability before accepting a candidate.
 */
public final class SwarmVerticalRoutePolicy {

    public static int candidateOffset(double targetHeightDelta, int attempt) {
        if (attempt < 0 || attempt > 1) {
            throw new IllegalArgumentException("Vertical route attempt must be 0 or 1.");
        }
        int direction = Double.isFinite(targetHeightDelta) && targetHeightDelta < -0.75
                ? -1
                : 1;
        return direction * (attempt + 1);
    }

    public static boolean preferVerticalFallback(
            boolean horizontalChoiceActive,
            boolean verticalPathReachable
    ) {
        return !horizontalChoiceActive && verticalPathReachable;
    }

    private SwarmVerticalRoutePolicy() {}
}
