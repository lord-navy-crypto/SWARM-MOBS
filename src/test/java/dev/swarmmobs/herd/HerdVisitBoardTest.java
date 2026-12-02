package dev.swarmmobs.herd;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HerdVisitBoardTest {
    private static UUID id(long n) { return new UUID(0, n); }

    @Test void capsPerPeerAndPreventsMultipleConcurrentVisits() {
        var b = new HerdVisitBoard();
        assertTrue(b.claim(id(1), id(9), 10));
        assertTrue(b.claim(id(1), id(9), 10));
        assertTrue(b.claim(id(2), id(9), 10));
        assertFalse(b.claim(id(3), id(9), 10));
        assertFalse(b.claim(id(1), id(8), 10));
        assertFalse(b.claim(id(3), id(3), 10));
        assertEquals(2, b.size(10));
        b.release(id(1), id(8));
        assertFalse(b.claim(id(3), id(9), 10));
        b.release(id(1), id(9));
        assertTrue(b.claim(id(3), id(9), 10));
    }

    @Test void expirationAndClockResetFreeReservations() {
        var b = new HerdVisitBoard();
        assertTrue(b.claim(id(1), id(9), 100));
        assertTrue(b.claim(id(2), id(9), 100));
        assertFalse(b.claim(id(3), id(9), 139));
        assertTrue(b.claim(id(3), id(9), 140));
        assertEquals(1, b.size(140));
        assertEquals(0, b.size(5));
    }

    @Test void globalCapIsBoundedAndReleasesCapacity() {
        var b = new HerdVisitBoard();
        for (int i = 0; i < HerdVisitBoard.MAX_VISITS; i++)
            assertTrue(b.claim(id(i), id(i + 1000), 10));
        assertFalse(b.claim(id(999), id(9999), 10));
        assertEquals(HerdVisitBoard.MAX_VISITS, b.size(10));
        b.release(id(0), id(1000));
        assertTrue(b.claim(id(999), id(9999), 10));
        assertEquals(0, b.size(50));
    }
}
