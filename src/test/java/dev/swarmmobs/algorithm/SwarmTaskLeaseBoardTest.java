package dev.swarmmobs.algorithm;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class SwarmTaskLeaseBoardTest {
    @Test
    void preventsDuplicateClaimUntilLeaseExpires() {
        var board = new SwarmTaskLeaseBoard(8);
        UUID first = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID second = UUID.fromString("00000000-0000-0000-0000-000000000002");

        assertTrue(board.tryClaim(42, first, 10, 20));
        assertFalse(board.tryClaim(42, second, 11, 20));
        assertTrue(board.tryClaim(42, second, 30, 20));
        assertEquals(second, board.get(42, 30).owner());
    }

    @Test
    void onlyOwnerCanReleaseAndOwnerCanRenew() {
        var board = new SwarmTaskLeaseBoard(8);
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();

        assertTrue(board.tryClaim(7, owner, 1, 10));
        assertFalse(board.release(7, other));
        assertTrue(board.tryClaim(7, owner, 5, 20));
        assertEquals(25, board.get(7, 5).expiresAtTick());
        assertTrue(board.release(7, owner));
        assertNull(board.get(7, 6));
    }

    @Test
    void leaseMemoryRemainsBoundedWithoutEvictingActiveClaims() {
        var board = new SwarmTaskLeaseBoard(2);
        UUID owner = UUID.randomUUID();
        board.tryClaim(1, owner, 1, 100);
        board.tryClaim(2, owner, 2, 100);
        assertFalse(board.tryClaim(3, owner, 3, 100));

        assertEquals(2, board.size(4));
        assertNotNull(board.get(1, 4));
        assertNotNull(board.get(2, 4));
        assertNull(board.get(3, 4));
    }

    @Test
    void rejectsInvalidLeaseRequests() {
        var board = new SwarmTaskLeaseBoard(2);
        assertThrows(IllegalArgumentException.class,
                () -> board.tryClaim(1, null, 0, 10));
        assertThrows(IllegalArgumentException.class,
                () -> board.tryClaim(1, UUID.randomUUID(), 0, 0));
    }
}
