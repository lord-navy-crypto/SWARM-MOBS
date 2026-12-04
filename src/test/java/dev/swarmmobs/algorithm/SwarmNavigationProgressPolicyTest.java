package dev.swarmmobs.algorithm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SwarmNavigationProgressPolicyTest {
    @Test void stationaryMobIsStalledEvenIfNativePathHasNotEnded() {
        assertTrue(SwarmNavigationProgressPolicy.isStalled(
                0.02, 0.0, false, 3.0, 0.12, 1.5));
    }

    @Test void lateralSlidingAfterPartialPathEndsIsStalled() {
        assertTrue(SwarmNavigationProgressPolicy.isStalled(
                0.8, 0.01, true, 3.0, 0.12, 1.5));
    }

    @Test void usefulProgressPreventsFalseStallAfterPathEnds() {
        assertFalse(SwarmNavigationProgressPolicy.isStalled(
                0.8, 0.6, true, 3.0, 0.12, 1.5));
    }

    @Test void lateralMotionIsNotAStallWhileNativePathStillAdvances() {
        assertFalse(SwarmNavigationProgressPolicy.isStalled(
                0.8, 0.01, false, 3.0, 0.12, 1.5));
    }

    @Test void movingAwayFromDestinationAfterPathEndsIsStalled() {
        assertTrue(SwarmNavigationProgressPolicy.isStalled(
                0.5, -0.2, true, 3.0, 0.12, 1.5));
    }

    @Test void nonFiniteSamplesNeverCreateFailureEvidence() {
        assertFalse(SwarmNavigationProgressPolicy.isStalled(
                Double.NaN, 0.0, true, 3.0, 0.12, 1.5));
    }

    @Test void nearbyDestinationIsNotClassifiedAsStalled() {
        assertFalse(SwarmNavigationProgressPolicy.isStalled(
                0.0, 0.0, true, 1.0, 0.12, 1.5));
    }

}
