package dev.swarmmobs.algorithm;

/**
 * Distinguishes physical motion from useful progress toward a stable waypoint.
 * A partial native path may end at an obstacle while the entity continues to
 * slide along its edge; that is a stall once the native path is done.
 */
public final class SwarmNavigationProgressPolicy {
    public static boolean isStalled(double displacement, double progressTowardDestination,
            boolean nativePathDone, double remainingDistance,
            double minimumProgress, double minimumRemaining) {
        if (!Double.isFinite(displacement)
                || !Double.isFinite(progressTowardDestination)
                || !Double.isFinite(remainingDistance)
                || !Double.isFinite(minimumProgress)
                || !Double.isFinite(minimumRemaining)
                || remainingDistance <= Math.max(0.0, minimumRemaining)) {
            return false;
        }
        if (displacement < Math.max(0.0, minimumProgress)) return true;
        return nativePathDone
                && progressTowardDestination < Math.max(0.0, minimumProgress);
    }

    private SwarmNavigationProgressPolicy() {}
}
