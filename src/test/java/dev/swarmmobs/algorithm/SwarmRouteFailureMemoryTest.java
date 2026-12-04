package dev.swarmmobs.algorithm;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SwarmRouteFailureMemoryTest {
    private static final long A = 40064L;
    private static final long B = 50064L;
    private static final SwarmRouteFailureCause PATH = SwarmRouteFailureCause.PATH_EVIDENCE_REJECTED;
    private static final SwarmRouteFailureCause COMMAND = SwarmRouteFailureCause.NAVIGATION_COMMAND_REJECTED;

    @Test void oneFailureDoesNotBlacklistANewlyObservedRoute() {
        var memory = new SwarmRouteFailureMemory();
        memory.reportFailure(PATH, A, 100);
        assertFalse(memory.shouldAvoid(A, 101, 2, 140));
    }

    @Test void repeatedFailuresTemporarilyAvoidTheSameCell() {
        var memory = new SwarmRouteFailureMemory();
        memory.reportFailure(PATH, A, 100);
        memory.reportFailure(PATH, A, 120);
        assertTrue(memory.shouldAvoid(A, 121, 2, 140));
        assertFalse(memory.shouldAvoid(B, 121, 2, 140));
    }

    @Test void differentFailureSourcesDoNotCombineIntoOneStreak() {
        var memory = new SwarmRouteFailureMemory();
        memory.reportFailure(PATH, A, 100);
        memory.reportFailure(COMMAND, A, 120);
        assertFalse(memory.shouldAvoid(A, 121, 2, 140));
        assertEquals(1, memory.failureCount(PATH, A, 121));
        assertEquals(1, memory.failureCount(COMMAND, A, 121));
        memory.reportFailure(PATH, A, 140);
        assertTrue(memory.shouldAvoid(PATH, A, 141, 2, 140));
    }

    @Test void nativeNavigationStallIsTrackedAsItsOwnFailureSource() {
        var memory = new SwarmRouteFailureMemory();
        memory.reportFailure(SwarmRouteFailureCause.NAVIGATION_STALLED, A, 100);
        memory.reportFailure(SwarmRouteFailureCause.NAVIGATION_STALLED, A, 120);
        assertTrue(memory.shouldAvoid(SwarmRouteFailureCause.NAVIGATION_STALLED,
                A, 121, 2, 140));
        assertFalse(memory.shouldAvoid(SwarmRouteFailureCause.PATH_EVIDENCE_REJECTED,
                A, 121, 2, 140));
        assertFalse(memory.shouldAvoid(SwarmRouteFailureCause.NAVIGATION_COMMAND_REJECTED,
                A, 121, 2, 140));
    }

    @Test void commandAcceptanceDoesNotErasePathOrStallEvidence() {
        var memory = new SwarmRouteFailureMemory();
        memory.reportFailure(PATH, A, 100);
        memory.reportFailure(PATH, A, 120);
        memory.reportFailure(COMMAND, A, 100);
        memory.reportFailure(COMMAND, A, 120);
        memory.reportFailure(SwarmRouteFailureCause.NAVIGATION_STALLED, A, 100);
        memory.reportFailure(SwarmRouteFailureCause.NAVIGATION_STALLED, A, 120);

        memory.reportCommandAccepted(A);
        assertTrue(memory.shouldAvoid(PATH, A, 121, 2, 140));
        assertFalse(memory.shouldAvoid(COMMAND, A, 121, 2, 140));
        assertTrue(memory.shouldAvoid(SwarmRouteFailureCause.NAVIGATION_STALLED,
                A, 121, 2, 140));
    }

    @Test void sameTickDuplicateFailureDoesNotInflateEvidence() {
        var memory = new SwarmRouteFailureMemory();
        memory.reportFailure(PATH, A, 100);
        memory.reportFailure(PATH, A, 100);
        assertEquals(1, memory.failureCount(PATH, A, 100));
        assertFalse(memory.shouldAvoid(A, 100, 2, 140));
    }

    @Test void successfulPathEvidenceClearsEveryCauseForThatCell() {
        var memory = new SwarmRouteFailureMemory();
        memory.reportFailure(PATH, A, 100);
        memory.reportFailure(PATH, A, 120);
        memory.reportFailure(COMMAND, A, 100);
        memory.reportFailure(COMMAND, A, 120);
        memory.reportSuccess(A);
        assertFalse(memory.shouldAvoid(A, 121, 2, 140));
        assertEquals(0, memory.failureCount(A, 121));
    }

    @Test void failureMemoryExpiresAndRejectsTimeTravel() {
        var memory = new SwarmRouteFailureMemory();
        memory.reportFailure(PATH, A, 100);
        memory.reportFailure(PATH, A, 120);
        assertFalse(memory.shouldAvoid(A, 120 + 240, 2, 140));
        memory.reportFailure(COMMAND, B, 500);
        memory.reportFailure(COMMAND, B, 490);
        assertEquals(1, memory.failureCount(B, 500));
    }

    @Test void memoryIsBoundedAcrossFailureSources() {
        var memory = new SwarmRouteFailureMemory();
        for (int i = 0; i < SwarmRouteFailureMemory.MAX_ENTRIES + 100; i++) {
            memory.reportFailure(i % 2 == 0 ? PATH : COMMAND, i + 1L, i + 1L);
        }
        assertTrue(memory.size(100_000L) <= SwarmRouteFailureMemory.MAX_ENTRIES);
    }
    @Test void outOfOrderSamplesCannotEraseNewerEvidence() {
        var memory = new SwarmRouteFailureMemory();
        memory.reportFailure(PATH, A, 100);
        memory.reportFailure(PATH, A, 120);
        memory.reportFailure(PATH, A, 110);
        assertFalse(memory.shouldAvoid(A, 110, 2, 140));
        assertTrue(memory.shouldAvoid(A, 121, 2, 140));
        assertEquals(2, memory.failureCount(PATH, A, 121));
    }

    @Test void capacityIsEnforcedWithAllEntriesStillFresh() {
        var memory = new SwarmRouteFailureMemory();
        for (int i = 0; i < SwarmRouteFailureMemory.MAX_ENTRIES + 100; i++) {
            memory.reportFailure(PATH, i, 100);
        }
        assertEquals(SwarmRouteFailureMemory.MAX_ENTRIES, memory.size(100));
        assertEquals(0, memory.failureCount(PATH, 0, 100));
        assertEquals(1, memory.failureCount(PATH, SwarmRouteFailureMemory.MAX_ENTRIES, 100));
    }

    @Test void individualLookupExpiresEvenBetweenCleanupPasses() {
        var memory = new SwarmRouteFailureMemory();
        memory.reportFailure(PATH, A, 100);
        memory.reportFailure(PATH, A, 120);
        assertTrue(memory.shouldAvoid(A, 360, 2, 1000));
        assertFalse(memory.shouldAvoid(A, 361, 2, 1000));
        assertEquals(0, memory.failureCount(A, 361));
    }
    @Test void feasibleProbeCannotErasePhysicalStallOrCommandRejection() {
        var memory = new SwarmRouteFailureMemory();
        for (long tick : new long[]{100, 120}) {
            memory.reportFailure(SwarmRouteFailureCause.PATH_EVIDENCE_REJECTED, A, tick);
            memory.reportFailure(SwarmRouteFailureCause.NAVIGATION_COMMAND_REJECTED, A, tick);
            memory.reportFailure(SwarmRouteFailureCause.NAVIGATION_STALLED, A, tick);
        }
        memory.reportPathEvidenceAccepted(A);
        assertFalse(memory.shouldAvoid(SwarmRouteFailureCause.PATH_EVIDENCE_REJECTED, A, 121, 2, 140));
        assertTrue(memory.shouldAvoid(SwarmRouteFailureCause.NAVIGATION_COMMAND_REJECTED, A, 121, 2, 140));
        assertTrue(memory.shouldAvoid(SwarmRouteFailureCause.NAVIGATION_STALLED, A, 121, 2, 140));
    }

}
