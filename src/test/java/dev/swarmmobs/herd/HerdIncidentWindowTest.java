package dev.swarmmobs.herd;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HerdIncidentWindowTest {
    private static UUID id(long n) { return new UUID(0,n); }

    @Test void noQueriesNeededUntilSameSpeciesIncidentMatures() {
        var w = new HerdIncidentWindow<String>();
        assertFalse(w.hasRecoverable("sheep", 0));
        w.record(id(1), "sheep", 100);
        assertFalse(w.hasRecoverable("sheep", 159));
        assertTrue(w.hasRecoverable("sheep", 160));
        assertFalse(w.hasRecoverable("cow", 160));
        assertEquals(100, w.lastHurt(id(1), 160));
        assertTrue(w.hasRecoverable("sheep", 299));
        assertFalse(w.hasRecoverable("sheep", 300));
        assertEquals(-1, w.lastHurt(id(1), 300));
    }

    @Test void newReportInvalidatesCachedEligibilityAndClockResetClears() {
        var w = new HerdIncidentWindow<String>();
        w.record(id(1), "sheep", 100);
        assertTrue(w.hasRecoverable("sheep", 160));
        w.record(id(1), "sheep", 160);
        assertFalse(w.hasRecoverable("sheep", 160));
        w.record(id(2), "cow", 160);
        assertTrue(w.hasRecoverable("cow", 220));
        assertTrue(w.hasRecoverable("sheep", 220));
        assertFalse(w.hasRecoverable("cow", 5));
        assertEquals(0, w.size(5));
    }

    @Test void memoryIsBoundedAndEvictsOldestReport() {
        var w = new HerdIncidentWindow<String>();
        for (int i=0; i<=HerdIncidentWindow.MAX_INCIDENTS; i++)
            w.record(id(i), "pig", 100);
        assertEquals(HerdIncidentWindow.MAX_INCIDENTS, w.size(100));
        assertEquals(-1, w.lastHurt(id(0), 100));
        assertEquals(100, w.lastHurt(id(1), 100));
        assertTrue(w.hasRecoverable("pig", 160));
        assertEquals(0, w.size(300));
    }
}
