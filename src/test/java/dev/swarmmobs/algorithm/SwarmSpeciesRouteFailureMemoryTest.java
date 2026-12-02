package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmAgentArchetype;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SwarmSpeciesRouteFailureMemoryTest {
    private static final long A = 40064L;
    private static final long B = 50064L;

    @Test
    void oneArchetypeCannotBlacklistAnotherArchetypesViableRoute() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        memory.reportFailure(SwarmAgentArchetype.FLANKER, A, 100);
        memory.reportFailure(SwarmAgentArchetype.FLANKER, A, 120);

        assertTrue(memory.shouldAvoid(SwarmAgentArchetype.FLANKER, A, 121, 2, 140));
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.ASSAULT, A, 121, 2, 140));
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.RANGED_SUPPORT, A, 121, 2, 160));
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.BREACHER, A, 121, 3, 200));
    }

    @Test
    void membersOfTheSameArchetypeShareFailureEvidence() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        memory.reportFailure(SwarmAgentArchetype.ASSAULT, A, 100);
        memory.reportFailure(SwarmAgentArchetype.ASSAULT, A, 120);

        assertEquals(2, memory.failureCount(SwarmAgentArchetype.ASSAULT, A, 121));
        assertTrue(memory.shouldAvoid(SwarmAgentArchetype.ASSAULT, A, 121, 2, 140));
    }

    @Test
    void successClearsOnlyTheMatchingArchetype() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        memory.reportFailure(SwarmAgentArchetype.FLANKER, A, 100);
        memory.reportFailure(SwarmAgentArchetype.FLANKER, A, 120);
        memory.reportFailure(SwarmAgentArchetype.ASSAULT, A, 100);
        memory.reportFailure(SwarmAgentArchetype.ASSAULT, A, 120);

        memory.reportSuccess(SwarmAgentArchetype.FLANKER, A);

        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.FLANKER, A, 121, 2, 140));
        assertTrue(memory.shouldAvoid(SwarmAgentArchetype.ASSAULT, A, 121, 2, 140));
    }

    @Test
    void differentCellsAndDifferentArchetypesRemainIndependent() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        memory.reportFailure(SwarmAgentArchetype.BREACHER, A, 100);
        memory.reportFailure(SwarmAgentArchetype.BREACHER, A, 120);
        memory.reportFailure(SwarmAgentArchetype.BREACHER, B, 120);

        assertTrue(memory.shouldAvoid(SwarmAgentArchetype.BREACHER, A, 121, 2, 200));
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.BREACHER, B, 121, 2, 200));
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.ASSAULT, A, 121, 2, 140));
    }

    @Test
    void expiryAndMemoryBoundsApplyToEveryArchetype() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        memory.reportFailure(SwarmAgentArchetype.FLANKER, A, 100);
        memory.reportFailure(SwarmAgentArchetype.FLANKER, A, 120);
        assertFalse(memory.shouldAvoid(SwarmAgentArchetype.FLANKER, A, 360, 2, 140));

        for (var archetype : SwarmAgentArchetype.values()) {
            for (int i = 0; i < SwarmRouteFailureMemory.MAX_ENTRIES + 100; i++) {
                // Distinct positions at one tick exercise the LRU size cap
                // without allowing the expiry window to prune the fixture.
                memory.reportFailure(archetype, i + 1L, 1_000L);
            }
            assertEquals(SwarmRouteFailureMemory.MAX_ENTRIES,
                    memory.size(archetype, 1_000L));
        }
        assertTrue(memory.size(10_000L) <= SwarmSpeciesRouteFailureMemory.MAX_TOTAL_ENTRIES);
    }

    @Test
    void rejectsMissingArchetypeInsteadOfSilentlyMixingEvidence() {
        var memory = new SwarmSpeciesRouteFailureMemory();
        assertThrows(NullPointerException.class,
                () -> memory.reportFailure(null, A, 100));
    }
}
