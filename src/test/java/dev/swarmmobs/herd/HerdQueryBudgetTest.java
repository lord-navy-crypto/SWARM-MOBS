package dev.swarmmobs.herd;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HerdQueryBudgetTest {
    private static UUID id(long value) { return new UUID(0, value); }

    @Test void enforcesHardPerTickLimit() {
        var budget = new HerdQueryBudget(8);
        for (int i = 0; i < 8; i++) assertTrue(budget.tryAcquire(100, id(i)));
        assertFalse(budget.tryAcquire(100, id(9)));
        assertEquals(8, budget.used(100));
        assertEquals(1, budget.waiting(100));
        assertEquals(0, budget.used(101));
    }

    @Test void fifoWaitersRotateAcrossTicksInsteadOfStarving() {
        var budget = new HerdQueryBudget(2);
        UUID a = id(1), b = id(2), c = id(3), d = id(4);
        assertTrue(budget.tryAcquire(100, a));
        assertTrue(budget.tryAcquire(100, b));
        assertFalse(budget.tryAcquire(100, c));
        assertFalse(budget.tryAcquire(100, d));
        assertFalse(budget.tryAcquire(101, a));
        assertFalse(budget.tryAcquire(101, b));
        assertTrue(budget.tryAcquire(101, c));
        assertTrue(budget.tryAcquire(101, d));
        assertTrue(budget.tryAcquire(102, a));
        assertTrue(budget.tryAcquire(102, b));
        assertEquals(0, budget.waiting(102));
    }

    @Test void cancellationAndExpiryDoNotBlockTheQueue() {
        var budget = new HerdQueryBudget(1);
        UUID a = id(1), b = id(2), c = id(3);
        assertTrue(budget.tryAcquire(100, a));
        assertFalse(budget.tryAcquire(100, b));
        assertFalse(budget.tryAcquire(100, c));
        budget.cancel(b);
        assertTrue(budget.tryAcquire(101, c));

        var expiring = new HerdQueryBudget(1);
        assertTrue(expiring.tryAcquire(10, a));
        assertFalse(expiring.tryAcquire(10, b));
        assertTrue(expiring.tryAcquire(10 + HerdQueryBudget.WAITER_TTL_TICKS, c));
        assertEquals(0, expiring.waiting(210));
    }

    @Test void nextTickAndClockResetRestoreCapacityAndClearWaiters() {
        var budget = new HerdQueryBudget(2);
        assertTrue(budget.tryAcquire(100, id(1)));
        assertTrue(budget.tryAcquire(100, id(2)));
        assertFalse(budget.tryAcquire(100, id(3)));
        assertFalse(budget.tryAcquire(101, id(1)));
        assertTrue(budget.tryAcquire(101, id(3)));
        assertTrue(budget.tryAcquire(5, id(4)));
        assertEquals(1, budget.used(5));
        assertEquals(0, budget.waiting(5));
    }

    @Test void rejectsInvalidTicksAndBoundsWaiterMemory() {
        var budget = new HerdQueryBudget(1);
        assertFalse(budget.tryAcquire(-1, id(1)));
        assertFalse(budget.tryAcquire(0, null));
        assertThrows(IllegalArgumentException.class, () -> new HerdQueryBudget(0));
        assertTrue(budget.tryAcquire(1, id(0)));
        for (int i = 1; i <= HerdQueryBudget.MAX_WAITERS + 10; i++)
            budget.tryAcquire(1, id(i));
        assertEquals(HerdQueryBudget.MAX_WAITERS, budget.waiting(1));
    }
}
