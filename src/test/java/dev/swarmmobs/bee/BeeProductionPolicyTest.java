package dev.swarmmobs.bee;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.swarmmobs.bee.BeeProductionPolicy.Action.*;

class BeeProductionPolicyTest {
    @Test void fullOccupiedHiveReservesConstructionMaterials() {
        assertEquals(EXPAND, BeeProductionPolicy.choose(true, true, 3, 3, 5, 5));
        assertEquals(NONE, BeeProductionPolicy.choose(false, true, 3, 3, 5, 5));
    }

    @Test void surplusCanBecomeOneProductionBatch() {
        assertEquals(HONEYCOMB, BeeProductionPolicy.choose(true, true, 2, 3, 5, 5));
        assertEquals(HONEYCOMB, BeeProductionPolicy.choose(false, true, 1, 3, 5, 5));
        assertEquals(NONE, BeeProductionPolicy.choose(true, false, 2, 3, 5, 5));
        assertEquals(1, BeeProductionPolicy.RETAINED_HONEY);
    }

    @Test void incompleteStockAndDisabledFeaturesDoNothing() {
        assertEquals(NONE, BeeProductionPolicy.choose(true, true, 3, 3, 4, 5));
        assertEquals(NONE, BeeProductionPolicy.choose(true, true, 1, 3, 1, 5));
        assertEquals(NONE, BeeProductionPolicy.choose(false, false, 1, 3, 5, 5));
        assertThrows(IllegalArgumentException.class,
                () -> BeeProductionPolicy.choose(true, true, -1, 3, 5, 5));
    }
}
