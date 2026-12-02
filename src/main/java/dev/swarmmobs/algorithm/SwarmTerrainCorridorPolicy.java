package dev.swarmmobs.algorithm;

import dev.swarmmobs.algorithm.SwarmCombatPlanner.Vec2;

/**
 * Bounded geometry for cheap same-level terrain corridor probes.
 *
 * This is deliberately not a pathfinder: it produces a small number of
 * deterministic sample points for the world policy to inspect in already
 * loaded chunks. Native Minecraft PathNavigation remains authoritative.
 */
public final class SwarmTerrainCorridorPolicy {
    public static final double MAX_CORRIDOR_BLOCKS = 4.0;
    public static final double SAMPLE_SPACING_BLOCKS = 0.75;
    public static final int MAX_SAMPLE_POINTS = 8;

    /**
     * Returns the number of intervals (and therefore one less than the number
     * of samples), or -1 when coordinates, distance or sample budget are invalid.
     */
    public static int intervalCount(Vec2 start, Vec2 end) {
        if (!finite(start) || !finite(end)) return -1;
        double distance = Math.hypot(end.x() - start.x(), end.z() - start.z());
        if (!Double.isFinite(distance) || distance > MAX_CORRIDOR_BLOCKS) return -1;
        int intervals = Math.max(1,
                (int) Math.ceil(distance / SAMPLE_SPACING_BLOCKS));
        return intervals + 1 <= MAX_SAMPLE_POINTS ? intervals : -1;
    }

    /** Returns a linearly spaced point for index in [0, intervals]. */
    public static Vec2 sample(Vec2 start, Vec2 end, int intervals, int index) {
        if (!finite(start) || !finite(end) || intervals < 1
                || intervals + 1 > MAX_SAMPLE_POINTS
                || index < 0 || index > intervals) {
            throw new IllegalArgumentException("Invalid terrain corridor sample");
        }
        double t = (double) index / intervals;
        return new Vec2(
                start.x() + (end.x() - start.x()) * t,
                start.z() + (end.z() - start.z()) * t
        );
    }

    private static boolean finite(Vec2 point) {
        return point != null && Double.isFinite(point.x()) && Double.isFinite(point.z());
    }

    private SwarmTerrainCorridorPolicy() {}
}
