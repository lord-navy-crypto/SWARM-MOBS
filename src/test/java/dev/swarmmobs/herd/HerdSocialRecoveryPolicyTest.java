package dev.swarmmobs.herd;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HerdSocialRecoveryPolicyTest {
    @Test void quietWindowMustFollowRealRecentEvent() {
        assertFalse(HerdSocialRecoveryPolicy.recentAndQuiet(100, -1));
        assertFalse(HerdSocialRecoveryPolicy.recentAndQuiet(99, 100));
        assertFalse(HerdSocialRecoveryPolicy.recentAndQuiet(159, 100));
        assertTrue(HerdSocialRecoveryPolicy.recentAndQuiet(160, 100));
        assertTrue(HerdSocialRecoveryPolicy.recentAndQuiet(299, 100));
        assertFalse(HerdSocialRecoveryPolicy.recentAndQuiet(300, 100));
    }

    @Test void visitsStopWithoutCrowdingOrRemotePursuit() {
        assertFalse(HerdSocialRecoveryPolicy.visitDistance(9.0));
        assertTrue(HerdSocialRecoveryPolicy.visitDistance(9.01));
        assertTrue(HerdSocialRecoveryPolicy.visitDistance(64));
        assertFalse(HerdSocialRecoveryPolicy.visitDistance(64.01));
        assertFalse(HerdSocialRecoveryPolicy.visitDistance(Double.NaN));
    }

    @Test void deadlinesSaturate() {
        assertEquals(140, HerdSocialRecoveryPolicy.later(100, 40));
        assertEquals(Long.MAX_VALUE, HerdSocialRecoveryPolicy.later(Long.MAX_VALUE - 1, 40));
    }
}
