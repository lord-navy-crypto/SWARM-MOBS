package dev.swarmmobs.bee;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BeeNectarObservationMemoryTest {
    @Test void repeatedSamplesAreNotNewTrips() {
        var memory = new BeeNectarObservationMemory();
        UUID bee = new UUID(0L, 1L);
        assertTrue(memory.claim(bee));
        assertFalse(memory.claim(bee));
        assertFalse(memory.claim(bee));
        memory.clear(bee);
        assertTrue(memory.claim(bee));
    }

    @Test void independentWorkersCanReportAndMemoryStaysBounded() {
        var memory = new BeeNectarObservationMemory();
        for (int i = 0; i < BeeNectarObservationMemory.MAX_TRACKED_BEES; i++)
            assertTrue(memory.claim(new UUID(0L, i)));
        assertFalse(memory.claim(new UUID(0L, 0L)));
        assertTrue(memory.claim(new UUID(1L, 0L)));
        assertEquals(BeeNectarObservationMemory.MAX_TRACKED_BEES, memory.size());
        assertFalse(memory.claim(new UUID(0L, 0L)));
        assertTrue(memory.claim(new UUID(0L, 1L)));
    }
}
