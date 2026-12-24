package dev.swarmmobs.algorithm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class SwarmExperienceMemoryTest {
    @Test
    void updatesOnlyExplicitlyRecordedOutcomesWithBoundedLearningRate() {
        var memory = new SwarmExperienceMemory(8, 1000, 0.25);
        memory.recordVerifiedOutcome(10, true, 1);
        memory.recordVerifiedOutcome(10, false, 2);

        var estimate = memory.estimate(10, 2);
        assertEquals(0.75, estimate.successRate(), 1e-9);
        assertEquals(2, estimate.observations());
        assertTrue(estimate.confidence() > 0);
    }

    @Test
    void confidenceDecaysAndEntryExpires() {
        var memory = new SwarmExperienceMemory(8, 100, 0.2);
        memory.recordVerifiedOutcome(10, true, 1);
        assertEquals(0.0125, memory.estimate(10, 91).confidence(), 1e-9);
        assertNull(memory.estimate(10, 101));
    }

    @Test
    void capacityIsBoundedAndEvictsLeastRecentlyUsed() {
        var memory = new SwarmExperienceMemory(2, 1000, 0.2);
        memory.recordVerifiedOutcome(1, true, 1);
        memory.recordVerifiedOutcome(2, true, 2);
        memory.estimate(1, 3);
        memory.recordVerifiedOutcome(3, false, 4);

        assertNotNull(memory.estimate(1, 5));
        assertNull(memory.estimate(2, 5));
        assertNotNull(memory.estimate(3, 5));
    }

    @Test
    void invalidConfigurationIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new SwarmExperienceMemory(0, 10, 0.2));
        assertThrows(IllegalArgumentException.class,
                () -> new SwarmExperienceMemory(4, 10, 1.5));
    }
}
