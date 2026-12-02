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
    @Test
    void movementTaskChangeClearsOldFailureStreakAndSpiderRecoveryAttempt() {
        var state = new SwarmAgentState();
        state.stabilizeSpecialization(
                SwarmTaskType.FLANK, SwarmSpecialization.FLANKER_LEFT, 10, 0);
        state.recordNavigationPathFailure(11, SwarmRole.FLANK_LEFT);
        state.recordNavigationPathFailure(12, SwarmRole.FLANK_LEFT);
        state.markSpiderFlankRecoveryAttempted();

        assertTrue(state.hasRecentNavigationPathFailure(SwarmRole.FLANK_LEFT, 12, 80));
        assertTrue(state.spiderFlankRecoveryAttempted());

        state.stabilizeSpecialization(
                SwarmTaskType.SEARCH, SwarmSpecialization.SCOUT, 13, 0);

        assertFalse(state.hasRecentNavigationPathFailure(SwarmRole.FLANK_LEFT, 13, 80));
        assertFalse(state.spiderFlankRecoveryAttempted());
    }
    @Test void acceptedCommandDoesNotEraseActiveRecoveryRole() {
        var state = new SwarmAgentState();
        state.holdSpiderRecoveryRole(SwarmRole.FLANK_RIGHT, 100);
        state.recordNavigationPathFailure(101, SwarmRole.FLANK_RIGHT);
        state.clearNavigationFailureStreak();
        assertEquals(SwarmRole.FLANK_RIGHT, state.activeSpiderRecoveryRole(110));
        assertTrue(state.spiderFlankRecoveryAttempted());
        assertFalse(state.hasRecentNavigationPathFailure(SwarmRole.FLANK_RIGHT, 110, 80));
        assertNull(state.activeSpiderRecoveryRole(180));
        assertFalse(state.spiderFlankRecoveryAttempted());
    }

    @Test void targetChangeInvalidatesRecoveryLease() {
        var state = new SwarmAgentState();
        state.bindTacticalTarget(new java.util.UUID(0, 1));
        state.holdSpiderRecoveryRole(SwarmRole.REAR_PRESSURE, 100);
        state.bindTacticalTarget(new java.util.UUID(0, 2));
        assertNull(state.activeSpiderRecoveryRole(101));
    }
    @Test void acceptedPathAndPhysicalArrivalAreDifferentEvents() {
        var state = new SwarmAgentState();
        var execution = state.waypointExecution();
        execution.accept(10, 4, 20);
        assertEquals(1, execution.acceptedCommands());
        assertEquals(0, execution.arrivedWaypoints());
        assertFalse(execution.observe(10, 1, 20));
        assertFalse(execution.observe(8, 4, 20));
        assertTrue(execution.observe(10, 4, 20));
        execution.accept(10.1, 4, 20);
        assertFalse(execution.observe(10, 4, 20));
        assertEquals(2, execution.acceptedCommands());
        assertEquals(1, execution.arrivedWaypoints());
    }

    @Test void cancelledOrReplacedWaypointCannotReportOldArrival() {
        var state = new SwarmAgentState();
        var execution = state.waypointExecution();
        execution.accept(10, 4, 20);
        execution.accept(14, 4, 20);
        assertFalse(execution.observe(10, 4, 20));
        state.clearNavigationTelemetry();
        assertFalse(execution.observe(14, 4, 20));
        assertEquals(0, execution.arrivedWaypoints());
        execution.accept(14, 4, 20);
        assertTrue(execution.observe(14, 4, 20));
        assertEquals(1, execution.arrivedWaypoints());
    }
    @Test void acceptedZombieRecoveryLeaseSurvivesPathSuccessAndExpires() {
        var state = new SwarmAgentState();
        state.holdAssaultRecoveryRole(SwarmRole.FLANK_RIGHT, 100);
        state.recordNavigationPathFailure(101, SwarmRole.FLANK_RIGHT);
        state.clearNavigationFailureStreak();
        assertEquals(SwarmRole.FLANK_RIGHT, state.activeAssaultRecoveryRole(120));
        assertTrue(state.assaultFlankRecoveryAttempted());
        assertNull(state.activeAssaultRecoveryRole(180));
        assertFalse(state.assaultFlankRecoveryAttempted());
    }

    @Test void targetChangeInvalidatesZombieRecoveryLease() {
        var state = new SwarmAgentState();
        state.bindTacticalTarget(new java.util.UUID(0, 1));
        state.holdAssaultRecoveryRole(SwarmRole.REAR_PRESSURE, 100);
        state.bindTacticalTarget(new java.util.UUID(0, 2));
        assertNull(state.activeAssaultRecoveryRole(101));
        assertFalse(state.assaultFlankRecoveryAttempted());
    }

}
