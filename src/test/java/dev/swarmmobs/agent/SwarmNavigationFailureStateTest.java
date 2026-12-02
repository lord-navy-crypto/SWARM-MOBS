package dev.swarmmobs.agent;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SwarmNavigationFailureStateTest {
    @Test
    void oneRejectionOrDuplicateSameTickDoesNotMarkAFlankUnavailable() {
        var state = new SwarmAgentState();
        state.recordNavigationPathFailure(100, SwarmRole.FLANK_LEFT);
        state.recordNavigationPathFailure(100, SwarmRole.FLANK_LEFT);

        assertFalse(state.hasRecentNavigationPathFailure(
                SwarmRole.FLANK_LEFT, 100, 80));
    }

    @Test
    void twoDistinctRejectedPlanTicksMarkOnlyTheFailedRole() {
        var state = new SwarmAgentState();
        state.recordNavigationPathFailure(100, SwarmRole.FLANK_LEFT);
        state.recordNavigationPathFailure(120, SwarmRole.FLANK_LEFT);

        assertTrue(state.hasRecentNavigationPathFailure(
                SwarmRole.FLANK_LEFT, 120, 80));
        assertFalse(state.hasRecentNavigationPathFailure(
                SwarmRole.FLANK_RIGHT, 120, 80));
    }

    @Test
    void successClearsFailureStreakAndTheNextFailureStartsFresh() {
        var state = new SwarmAgentState();
        state.recordNavigationPathFailure(100, SwarmRole.FLANK_RIGHT);
        state.recordNavigationPathFailure(120, SwarmRole.FLANK_RIGHT);
        state.clearRecentNavigationPathFailure();

        assertFalse(state.hasRecentNavigationPathFailure(
                SwarmRole.FLANK_RIGHT, 121, 80));
        state.recordNavigationPathFailure(122, SwarmRole.FLANK_RIGHT);
        assertFalse(state.hasRecentNavigationPathFailure(
                SwarmRole.FLANK_RIGHT, 122, 80));
    }

    @Test
    void aDifferentRoleOrExpiredGapStartsANewStreak() {
        var state = new SwarmAgentState();
        state.recordNavigationPathFailure(100, SwarmRole.FLANK_LEFT);
        state.recordNavigationPathFailure(120, SwarmRole.FLANK_RIGHT);
        assertFalse(state.hasRecentNavigationPathFailure(
                SwarmRole.FLANK_RIGHT, 120, 80));
        state.recordNavigationPathFailure(121, SwarmRole.FLANK_RIGHT);
        assertTrue(state.hasRecentNavigationPathFailure(
                SwarmRole.FLANK_RIGHT, 121, 80));

        state.recordNavigationPathFailure(202, SwarmRole.FLANK_RIGHT);
        assertFalse(state.hasRecentNavigationPathFailure(
                SwarmRole.FLANK_RIGHT, 202, 80));
    }

    @Test
    void targetTimeAndRoleValidationPreventStaleFailureFeedback() {
        var state = new SwarmAgentState();
        state.recordNavigationPathFailure(100, SwarmRole.FLANK_LEFT);
        state.recordNavigationPathFailure(120, SwarmRole.FLANK_LEFT);
        assertFalse(state.hasRecentNavigationPathFailure(
                SwarmRole.FLANK_LEFT, 99, 80));
        assertFalse(state.hasRecentNavigationPathFailure(
                SwarmRole.FLANK_LEFT, 200, 80));
        assertFalse(state.hasRecentNavigationPathFailure(
                null, 120, 80));
    }
}
