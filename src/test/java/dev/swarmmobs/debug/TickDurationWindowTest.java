package dev.swarmmobs.debug;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TickDurationWindowTest {
    @Test
    void emptyWindowAndInvalidInputs() {
        assertEquals(0, new TickDurationWindow(2).snapshot().count());
        assertThrows(IllegalArgumentException.class, () -> new TickDurationWindow(0));
        assertThrows(IllegalArgumentException.class, () -> new TickDurationWindow(2).add(-1));
    }

    @Test
    void nearestRankAndStrictOverBudget() {
        var w = new TickDurationWindow(20);
        for (int i = 1; i <= 18; i++) w.add(i * 1_000_000L);
        w.add(50_000_000L);
        w.add(60_000_000L);
        var s = w.snapshot();
        assertEquals(20, s.count());
        assertEquals(14.05, s.meanMs(), 1e-9);
        assertEquals(50.0, s.p95Ms(), 1e-9);
        assertEquals(60.0, s.maxMs(), 1e-9);
        assertEquals(1, s.over50ms());
    }

    @Test
    void wraparoundEvictsOldestAndSnapshotsDoNotMutate() {
        var w = new TickDurationWindow(3);
        w.add(90_000_000L);
        w.add(10_000_000L);
        assertEquals(90.0, w.snapshot().maxMs());
        w.add(20_000_000L);
        w.add(30_000_000L);
        var s = w.snapshot();
        assertEquals(3, s.count());
        assertEquals(20.0, s.meanMs());
        assertEquals(30.0, s.p95Ms());
        assertEquals(0, s.over50ms());
        assertEquals(s, w.snapshot());
    }
}
