package dev.swarmmobs.herd;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HerdQueryBudgetTest {
    @Test void enforcesHardPerTickLimit() {
        var budget = new HerdQueryBudget(8);
        for (int i = 0; i < 8; i++) assertTrue(budget.tryAcquire(100));
        assertFalse(budget.tryAcquire(100));
        assertEquals(8, budget.used(100));
        assertEquals(0, budget.used(101));
    }

    @Test void nextTickRestoresCapacityAndClockResetIsSafe() {
        var budget = new HerdQueryBudget(2);
        assertTrue(budget.tryAcquire(100));
        assertTrue(budget.tryAcquire(100));
        assertFalse(budget.tryAcquire(100));
        assertTrue(budget.tryAcquire(101));
        assertEquals(1, budget.used(101));
        assertTrue(budget.tryAcquire(5));
        assertEquals(1, budget.used(5));
    }

    @Test void invalidTicksAndInvalidBudgetsAreRejected() {
        var budget = new HerdQueryBudget(1);
        assertFalse(budget.tryAcquire(-1));
        assertThrows(IllegalArgumentException.class, () -> new HerdQueryBudget(0));
    }
}
