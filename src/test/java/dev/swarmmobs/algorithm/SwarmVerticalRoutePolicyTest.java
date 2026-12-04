package dev.swarmmobs.algorithm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SwarmVerticalRoutePolicyTest {

    @Test
    void candidatesFollowTheObservedElevationDirection() {
        assertEquals(1, SwarmVerticalRoutePolicy.candidateOffset(4.0, 0));
        assertEquals(2, SwarmVerticalRoutePolicy.candidateOffset(4.0, 1));
        assertEquals(-1, SwarmVerticalRoutePolicy.candidateOffset(-4.0, 0));
        assertEquals(-2, SwarmVerticalRoutePolicy.candidateOffset(-4.0, 1));
    }

    @Test
    void nearlyLevelTargetStillAllowsAOneOrTwoBlockStepUpProbe() {
        assertEquals(1, SwarmVerticalRoutePolicy.candidateOffset(0.0, 0));
        assertEquals(2, SwarmVerticalRoutePolicy.candidateOffset(0.0, 1));
    }

    @Test
    void verticalFallbackIsUsedOnlyWhenHorizontalCandidatesFail() {
        assertTrue(SwarmVerticalRoutePolicy.preferVerticalFallback(false, true));
        assertFalse(SwarmVerticalRoutePolicy.preferVerticalFallback(true, true));
        assertFalse(SwarmVerticalRoutePolicy.preferVerticalFallback(false, false));
    }

    @Test
    void candidateIndexIsStrictlyBounded() {
        assertThrows(IllegalArgumentException.class,
                () -> SwarmVerticalRoutePolicy.candidateOffset(1.0, -1));
        assertThrows(IllegalArgumentException.class,
                () -> SwarmVerticalRoutePolicy.candidateOffset(1.0, 2));
    }
}
