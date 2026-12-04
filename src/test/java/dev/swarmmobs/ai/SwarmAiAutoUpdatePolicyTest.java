package dev.swarmmobs.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SwarmAiAutoUpdatePolicyTest {

    @Test
    void autoRefreshRequiresEveryExplicitEnableSwitch() {
        assertFalse(SwarmAiAutoUpdatePolicy.isConfigured(true, true, true, false));
        assertFalse(SwarmAiAutoUpdatePolicy.isConfigured(true, true, false, true));
        assertFalse(SwarmAiAutoUpdatePolicy.isConfigured(false, true, true, true));
        assertTrue(SwarmAiAutoUpdatePolicy.isConfigured(true, true, true, true));
    }

    @Test
    void schedulerOnlyRunsWhenIntervalIsDue() {
        assertTrue(SwarmAiAutoUpdatePolicy.isDue(100L, Long.MIN_VALUE));
        assertFalse(SwarmAiAutoUpdatePolicy.isDue(199L, 200L));
        assertTrue(SwarmAiAutoUpdatePolicy.isDue(200L, 200L));
        assertTrue(SwarmAiAutoUpdatePolicy.isDue(250L, 200L));
    }

    @Test
    void inFlightRequestsAndLowServerTimePreventNewInference() {
        assertFalse(request(true, true, false, true));
        assertFalse(request(true, false, true, true));
    }

    @Test
    void missingEligibleSwarmPreventsInference() {
        assertFalse(SwarmAiAutoUpdatePolicy.shouldRequest(
                true, true, true, true,
                false, true, false,
                200L, 200L
        ));
    }

    @Test
    void dueRequestIsAllowedOnlyWhenAllGatesPass() {
        assertTrue(request(false, true, true, true));
    }

    @Test
    void intervalIsClampedAndOverflowSafe() {
        assertEquals(300L, SwarmAiAutoUpdatePolicy.nextRequestTick(100L, 200));
        assertEquals(2500L, SwarmAiAutoUpdatePolicy.nextRequestTick(100L, Integer.MAX_VALUE));
        assertEquals(Long.MAX_VALUE, SwarmAiAutoUpdatePolicy.nextRequestTick(
                Long.MAX_VALUE - 10L, 200
        ));
    }

    private static boolean request(
            boolean inFlight,
            boolean hasTime,
            boolean eligible,
            boolean due
    ) {
        return SwarmAiAutoUpdatePolicy.shouldRequest(
                true, true, true, true,
                inFlight, hasTime, eligible,
                200L, due ? 200L : 201L
        );
    }
}
