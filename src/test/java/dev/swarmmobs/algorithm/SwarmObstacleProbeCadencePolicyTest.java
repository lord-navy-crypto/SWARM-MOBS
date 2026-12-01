package dev.swarmmobs.algorithm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SwarmObstacleProbeCadencePolicyTest {
    @Test
    void firstProbeIsImmediate() {
        assertTrue(SwarmObstacleProbeCadencePolicy.shouldProbe(
                10, Long.MIN_VALUE, 0, 0, 0, 0, 6));
    }

    @Test
    void stableDestinationWaitsForConfiguredInterval() {
        assertFalse(SwarmObstacleProbeCadencePolicy.shouldProbe(
                14, 10, 4, 8, 4.2, 8.1, 6));
        assertTrue(SwarmObstacleProbeCadencePolicy.shouldProbe(
                16, 10, 4, 8, 4.2, 8.1, 6));
    }

    @Test
    void meaningfulDestinationChangeTriggersImmediateProbe() {
        assertTrue(SwarmObstacleProbeCadencePolicy.shouldProbe(
                11, 10, 0, 0, 1, 0, 20));
    }

    @Test
    void invalidDestinationAndNegativeClockAreRejected() {
        assertFalse(SwarmObstacleProbeCadencePolicy.shouldProbe(
                -1, Long.MIN_VALUE, 0, 0, 0, 0, 6));
        assertFalse(SwarmObstacleProbeCadencePolicy.shouldProbe(
                10, 9, 0, 0, Double.NaN, 0, 6));
    }

    @Test
    void backwardsClockForcesFreshProbe() {
        assertTrue(SwarmObstacleProbeCadencePolicy.shouldProbe(
                5, 10, 0, 0, 0, 0, 6));
    }
}
