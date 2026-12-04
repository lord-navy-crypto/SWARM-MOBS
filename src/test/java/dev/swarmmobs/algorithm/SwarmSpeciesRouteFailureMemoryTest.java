package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmAgentArchetype;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SwarmSpeciesRouteFailureMemoryTest {
    private static final long A = 40064L;
    private static final long B = 50064L;
    private static final SwarmRouteFailureCause PATH = SwarmRouteFailureCause.PATH_EVIDENCE_REJECTED;
    private static final SwarmRouteFailureCause COMMAND = SwarmRouteFailureCause.NAVIGATION_COMMAND_REJECTED;

    @Test
    void oneArchetypeCannotBlacklistAnotherArchetypesViableRoute() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        memory.reportFailure(SwarmAgentArchetype.FLANKER, PATH, A, 100);
        memory.reportFailure(SwarmAgentArchetype.FLANKER, PATH, A, 120);
        assertTrue(memory.shouldAvoid(SwarmAgentArchetype.FLANKER, A, 121, 2, 140));
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.ASSAULT, A, 121, 2, 140));
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.RANGED_SUPPORT, A, 121, 2, 160));
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.BREACHER, A, 121, 3, 200));
    }

    @Test
    void membersOfTheSameArchetypeShareFailureEvidence() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        memory.reportFailure(SwarmAgentArchetype.ASSAULT, PATH, A, 100);
        memory.reportFailure(SwarmAgentArchetype.ASSAULT, PATH, A, 120);
        assertEquals(2, memory.failureCount(SwarmAgentArchetype.ASSAULT, PATH, A, 121));
        assertTrue(memory.shouldAvoid(SwarmAgentArchetype.ASSAULT, PATH, A, 121, 2, 140));
    }

    @Test
    void differentFailureSourcesDoNotPoolAcrossOneArchetype() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        memory.reportFailure(SwarmAgentArchetype.FLANKER, PATH, A, 100);
        memory.reportFailure(SwarmAgentArchetype.FLANKER, COMMAND, A, 120);
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.FLANKER, A, 121, 2, 140));
        assertEquals(1, memory.failureCount(SwarmAgentArchetype.FLANKER, PATH, A, 121));
        assertEquals(1, memory.failureCount(SwarmAgentArchetype.FLANKER, COMMAND, A, 121));
    }

    @Test
    void nativeNavigationStallMemoryRemainsSpeciesSpecific() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        memory.reportFailure(SwarmAgentArchetype.ASSAULT,
                SwarmRouteFailureCause.NAVIGATION_STALLED, A, 100);
        memory.reportFailure(SwarmAgentArchetype.ASSAULT,
                SwarmRouteFailureCause.NAVIGATION_STALLED, A, 120);
        assertTrue(memory.shouldAvoid(SwarmAgentArchetype.ASSAULT,
                SwarmRouteFailureCause.NAVIGATION_STALLED, A, 121, 2, 140));
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.FLANKER,
                SwarmRouteFailureCause.NAVIGATION_STALLED, A, 121, 2, 140));
    }

    @Test
    void commandAcceptanceClearsOnlyThatArchetypesCommandRejection() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        for (long tick : new long[]{100, 120}) {
            memory.reportFailure(SwarmAgentArchetype.ASSAULT, COMMAND, A, tick);
            memory.reportFailure(SwarmAgentArchetype.ASSAULT,
                    SwarmRouteFailureCause.NAVIGATION_STALLED, A, tick);
            memory.reportFailure(SwarmAgentArchetype.FLANKER, COMMAND, A, tick);
        }
        memory.reportCommandAccepted(SwarmAgentArchetype.ASSAULT, A);
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.ASSAULT, COMMAND, A, 121, 2, 140));
        assertTrue(memory.shouldAvoid(SwarmAgentArchetype.ASSAULT,
                SwarmRouteFailureCause.NAVIGATION_STALLED, A, 121, 2, 140));
        assertTrue(memory.shouldAvoid(SwarmAgentArchetype.FLANKER, COMMAND, A, 121, 2, 140));
    }

    @Test
    void successClearsOnlyTheMatchingArchetypeAndCell() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        for (long tick : new long[]{100, 120}) {
            memory.reportFailure(SwarmAgentArchetype.FLANKER, PATH, A, tick);
            memory.reportFailure(SwarmAgentArchetype.ASSAULT, PATH, A, tick);
        }
        memory.reportSuccess(SwarmAgentArchetype.FLANKER, A);
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.FLANKER, A, 121, 2, 140));
        assertTrue(memory.shouldAvoid(SwarmAgentArchetype.ASSAULT, A, 121, 2, 140));
    }

    @Test
    void differentCellsAndDifferentArchetypesRemainIndependent() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        memory.reportFailure(SwarmAgentArchetype.BREACHER, PATH, A, 100);
        memory.reportFailure(SwarmAgentArchetype.BREACHER, PATH, A, 120);
        memory.reportFailure(SwarmAgentArchetype.BREACHER, PATH, B, 120);
        assertTrue(memory.shouldAvoid(SwarmAgentArchetype.BREACHER, A, 121, 2, 200));
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.BREACHER, B, 121, 2, 200));
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.ASSAULT, A, 121, 2, 140));
    }

    @Test
    void expiryAndMemoryBoundsApplyToEachArchetypeAndSourceTogether() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        memory.reportFailure(SwarmAgentArchetype.FLANKER, PATH, A, 100);
        memory.reportFailure(SwarmAgentArchetype.FLANKER, PATH, A, 120);
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.FLANKER, A, 360, 2, 140));
        for (var archetype : SwarmAgentArchetype.values()) {
            for (int i = 0; i < SwarmRouteFailureMemory.MAX_ENTRIES / 2; i++) {
                long cell = i + 1L;
                memory.reportFailure(archetype, PATH, cell, 1_000L);
                memory.reportFailure(archetype, COMMAND, cell, 1_000L);
            }
            assertEquals(SwarmRouteFailureMemory.MAX_ENTRIES,
                    memory.size(archetype, 1_000L));
        }
        assertEquals(SwarmSpeciesRouteFailureMemory.MAX_TOTAL_ENTRIES, memory.size(1_000L));
    }

    @Test
    void rejectsMissingArchetypeOrCauseInsteadOfSilentlyMixingEvidence() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        assertThrows(NullPointerException.class,
                () -> memory.reportFailure(null, PATH, A, 100));
        assertThrows(NullPointerException.class,
                () -> memory.reportFailure(SwarmAgentArchetype.ASSAULT, null, A, 100));
    }
}
