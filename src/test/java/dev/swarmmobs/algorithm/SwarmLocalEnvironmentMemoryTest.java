package dev.swarmmobs.algorithm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class SwarmLocalEnvironmentMemoryTest {
    @Test
    void expiresAndDecaysLocalObservations() {
        var memory = new SwarmLocalEnvironmentMemory(4, 100);
        memory.observe(7L, SwarmLocalEnvironmentMemory.Traversability.HAZARDOUS, 1.0, 10);

        assertEquals(0.5, memory.get(7L, 60).confidence(), 1e-9);
        assertNull(memory.get(7L, 110));
        assertEquals(0, memory.size(110));
    }

    @Test
    void capacityEvictsLeastRecentlyUsedCell() {
        var memory = new SwarmLocalEnvironmentMemory(2, 1000);
        memory.observe(1, SwarmLocalEnvironmentMemory.Traversability.CLEAR, 1, 1);
        memory.observe(2, SwarmLocalEnvironmentMemory.Traversability.BLOCKED, 1, 2);
        memory.get(1, 3);
        memory.observe(3, SwarmLocalEnvironmentMemory.Traversability.UNKNOWN, 0.5, 4);

        assertNotNull(memory.get(1, 5));
        assertNull(memory.get(2, 5));
        assertNotNull(memory.get(3, 5));
    }

    @Test
    void explicitInvalidationAndClearReleaseMemory() {
        var memory = new SwarmLocalEnvironmentMemory(4, 100);
        memory.observe(1, SwarmLocalEnvironmentMemory.Traversability.CLEAR, 1, 1);
        memory.invalidate(1);
        assertEquals(0, memory.size(2));
        memory.observe(2, SwarmLocalEnvironmentMemory.Traversability.CLEAR, 1, 2);
        memory.clear();
        assertEquals(0, memory.size(3));
    }

    @Test
    void rejectsInvalidObservation() {
        var memory = new SwarmLocalEnvironmentMemory(4, 100);
        assertThrows(IllegalArgumentException.class, () ->
                memory.observe(1, SwarmLocalEnvironmentMemory.Traversability.CLEAR, 1.2, 1));
    }
}
