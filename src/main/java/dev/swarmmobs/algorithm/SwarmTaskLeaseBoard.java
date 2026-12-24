package dev.swarmmobs.algorithm;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Bounded short-lived task reservations. The caller first chooses a winner
 * using the deterministic local auction policy, then reserves the task here.
 * This board prevents stale duplicate work; it is not a global consensus layer.
 * All operations are expected on the logical server thread.
 */
public final class SwarmTaskLeaseBoard {
    public record Lease(UUID owner, long expiresAtTick) {}

    private final int capacity;
    private final LinkedHashMap<Long, Lease> leases =
            new LinkedHashMap<>(16, 0.75f, true);

    public SwarmTaskLeaseBoard(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        this.capacity = capacity;
    }

    public boolean tryClaim(long taskKey, UUID owner, long nowTick, long durationTicks) {
        if (owner == null || nowTick < 0 || durationTicks <= 0) {
            throw new IllegalArgumentException("invalid task lease request");
        }
        prune(nowTick);
        Lease existing = leases.get(taskKey);
        if (existing != null && !existing.owner().equals(owner)) return false;
        leases.put(taskKey, new Lease(owner, safeAdd(nowTick, durationTicks)));
        trim();
        return true;
    }

    public boolean release(long taskKey, UUID owner) {
        if (owner == null) return false;
        Lease existing = leases.get(taskKey);
        if (existing == null || !existing.owner().equals(owner)) return false;
        leases.remove(taskKey);
        return true;
    }

    public Lease get(long taskKey, long nowTick) {
        if (nowTick < 0) throw new IllegalArgumentException("tick must be nonnegative");
        prune(nowTick);
        return leases.get(taskKey);
    }

    public int size(long nowTick) {
        prune(nowTick);
        return leases.size();
    }

    public void clear() {
        leases.clear();
    }

    private void prune(long nowTick) {
        leases.entrySet().removeIf(entry -> entry.getValue().expiresAtTick() <= nowTick);
    }

    private void trim() {
        while (leases.size() > capacity) {
            Iterator<Map.Entry<Long, Lease>> iterator = leases.entrySet().iterator();
            iterator.next();
            iterator.remove();
        }
    }

    private static long safeAdd(long a, long b) {
        return Long.MAX_VALUE - a < b ? Long.MAX_VALUE : a + b;
    }
}
