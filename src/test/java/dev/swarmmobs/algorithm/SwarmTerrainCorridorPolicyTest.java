package dev.swarmmobs.algorithm;

import dev.swarmmobs.algorithm.SwarmCombatPlanner.Vec2;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SwarmTerrainCorridorPolicyTest {
    @Test
    void samplesShortLateralCorridorAtBoundedSpacing() {
        Vec2 start = new Vec2(0.0, 0.0);
        Vec2 end = new Vec2(2.5, 0.0);
        int intervals = SwarmTerrainCorridorPolicy.intervalCount(start, end);
        assertEquals(4, intervals);
        assertEquals(5, intervals + 1);
        assertEquals(start, SwarmTerrainCorridorPolicy.sample(start, end, intervals, 0));
        assertEquals(new Vec2(1.25, 0.0),
                SwarmTerrainCorridorPolicy.sample(start, end, intervals, 2));
        assertEquals(end,
                SwarmTerrainCorridorPolicy.sample(start, end, intervals, intervals));
    }

    @Test
    void acceptsMaximumLengthWithinTheFixedSampleBudget() {
        int intervals = SwarmTerrainCorridorPolicy.intervalCount(
                new Vec2(0, 0), new Vec2(4, 0));
        assertEquals(6, intervals);
        assertTrue(intervals + 1 <= SwarmTerrainCorridorPolicy.MAX_SAMPLE_POINTS);
    }

    @Test
    void rejectsLongOrInvalidCorridorsInsteadOfDoingUnboundedWork() {
        assertEquals(-1, SwarmTerrainCorridorPolicy.intervalCount(
                new Vec2(0, 0), new Vec2(4.01, 0)));
        assertEquals(-1, SwarmTerrainCorridorPolicy.intervalCount(
                new Vec2(Double.NaN, 0), new Vec2(1, 0)));
        assertEquals(-1, SwarmTerrainCorridorPolicy.intervalCount(
                new Vec2(0, 0), new Vec2(0, Double.POSITIVE_INFINITY)));
        assertEquals(-1, SwarmTerrainCorridorPolicy.intervalCount(
                null, new Vec2(1, 0)));
    }

    @Test
    void degenerateCorridorRemainsBoundedAndSamplesItsEndpoint() {
        Vec2 point = new Vec2(3, -2);
        int intervals = SwarmTerrainCorridorPolicy.intervalCount(point, point);
        assertEquals(1, intervals);
        assertEquals(point, SwarmTerrainCorridorPolicy.sample(point, point, intervals, 1));
    }

    @Test
    void rejectsOutOfRangeSampleIndicesAndInvalidIntervalCounts() {
        Vec2 start = new Vec2(0, 0), end = new Vec2(1, 0);
        assertThrows(IllegalArgumentException.class,
                () -> SwarmTerrainCorridorPolicy.sample(start, end, 1, -1));
        assertThrows(IllegalArgumentException.class,
                () -> SwarmTerrainCorridorPolicy.sample(start, end, 1, 2));
        assertThrows(IllegalArgumentException.class,
                () -> SwarmTerrainCorridorPolicy.sample(start, end, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> SwarmTerrainCorridorPolicy.sample(
                        start, end, SwarmTerrainCorridorPolicy.MAX_SAMPLE_POINTS, 0));
    }
}
