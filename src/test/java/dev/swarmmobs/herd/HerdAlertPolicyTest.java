package dev.swarmmobs.herd;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HerdAlertPolicyTest {
    @Test void onlyObservableCurrentPeerEventsQualify() {
        assertTrue(HerdAlertPolicy.observable(true, true, true, true));
        assertFalse(HerdAlertPolicy.observable(false, true, true, true));
        assertFalse(HerdAlertPolicy.observable(true, false, true, true));
        assertFalse(HerdAlertPolicy.observable(true, true, false, true));
        assertFalse(HerdAlertPolicy.observable(true, true, true, false));
    }

    @Test void samplingIsRateLimited() {
        assertTrue(HerdAlertPolicy.due(100, 100));
        long next = HerdAlertPolicy.nextSample(100);
        assertEquals(120, next);
        assertFalse(HerdAlertPolicy.due(119, next));
        assertTrue(HerdAlertPolicy.due(120, next));
        assertFalse(HerdAlertPolicy.due(-1, -1));
        assertEquals(Long.MAX_VALUE, HerdAlertPolicy.nextSample(Long.MAX_VALUE - 1));
    }
}
