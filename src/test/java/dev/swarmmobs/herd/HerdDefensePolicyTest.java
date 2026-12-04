package dev.swarmmobs.herd;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HerdDefensePolicyTest {
    @Test void directNearbyAdultResponseOnly() {
        assertTrue(HerdDefensePolicy.eligible(true,true,true,true,4,100,100));
        assertFalse(HerdDefensePolicy.eligible(false,true,true,true,1,100,100));
        assertFalse(HerdDefensePolicy.eligible(true,false,true,true,1,100,100));
        assertFalse(HerdDefensePolicy.eligible(true,true,false,true,1,100,100));
        assertFalse(HerdDefensePolicy.eligible(true,true,true,false,1,100,100));
        assertFalse(HerdDefensePolicy.eligible(true,true,true,true,4.01,100,100));
        assertFalse(HerdDefensePolicy.eligible(true,true,true,true,Double.NaN,100,100));
    }

    @Test void cooldownIsBoundedAndInclusive() {
        long next = HerdDefensePolicy.nextAllowed(100);
        assertEquals(140, next);
        assertFalse(HerdDefensePolicy.eligible(true,true,true,true,1,139,next));
        assertTrue(HerdDefensePolicy.eligible(true,true,true,true,1,140,next));
        assertEquals(Long.MAX_VALUE, HerdDefensePolicy.nextAllowed(Long.MAX_VALUE-1));
    }
}
