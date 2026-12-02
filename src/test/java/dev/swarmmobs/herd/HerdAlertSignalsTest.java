package dev.swarmmobs.herd;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HerdAlertSignalsTest {
    private static UUID id(long value) { return new UUID(0, value); }

    @Test void signalIsAvailableOnlyBeforeExpiry() {
        var signals = new HerdAlertSignals();
        signals.publish(id(1), 100, 40);
        assertTrue(signals.isActive(id(1), 100));
        assertTrue(signals.isActive(id(1), 139));
        assertFalse(signals.isActive(id(1), 140));
        assertEquals(0, signals.size(140));
    }

    @Test void republishingRefreshesSignalAndMovesItToNewestPosition() {
        var signals = new HerdAlertSignals();
        signals.publish(id(1), 100, 40);
        signals.publish(id(2), 100, 40);
        signals.publish(id(1), 120, 40);
        assertTrue(signals.isActive(id(1), 150));
        assertFalse(signals.isActive(id(2), 150));
    }

    @Test void signalMemoryIsBounded() {
        var signals = new HerdAlertSignals();
        for (int i = 0; i <= HerdAlertSignals.MAX_SIGNALS; i++)
            signals.publish(id(i), 100, 40);
        assertEquals(HerdAlertSignals.MAX_SIGNALS, signals.size(140));
        assertFalse(signals.isActive(id(0), 100));
        assertTrue(signals.isActive(id(1), 100));
    }

    @Test void invalidSignalsAreIgnored() {
        var signals = new HerdAlertSignals();
        signals.publish(null, 100, 40);
        signals.publish(id(1), -1, 40);
        signals.publish(id(2), 100, 0);
        assertEquals(0, signals.size(100));
        assertFalse(signals.isActive(id(1), -1));
    }
}
