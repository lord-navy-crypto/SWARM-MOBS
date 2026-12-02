package dev.swarmmobs.herd;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Per-dimension FIFO token budget. Waiters are bounded and expire, so a
 * stable entity tick order cannot monopolize every future query slot.
 */
public final class HerdQueryBudget {
    public static final int DEFAULT_MAX_PER_TICK = 8;
    public static final int MAX_WAITERS = 4096;
    public static final long WAITER_TTL_TICKS = 200L;

    private final int maximum;
    private final Map<UUID, Long> waiters = new LinkedHashMap<>();
    private long tick = -1L;
    private int used;

    public HerdQueryBudget(int maximum) {
        if (maximum < 1) throw new IllegalArgumentException("maximum must be positive");
        this.maximum = maximum;
    }

    public boolean tryAcquire(long now, UUID requester) {
        if (now < 0 || requester == null) return false;
        rollTick(now);
        discardExpiredHead(now);

        if (waiters.containsKey(requester)) {
            waiters.put(requester, now);
            discardExpiredHead(now);
            if (!isHead(requester) || used >= maximum) return false;
            waiters.remove(requester);
            used++;
            return true;
        }

        if (!waiters.isEmpty()) {
            enqueue(requester, now);
            return false;
        }
        if (used >= maximum) {
            enqueue(requester, now);
            return false;
        }
        used++;
        return true;
    }

    public void cancel(UUID requester) {
        if (requester != null) waiters.remove(requester);
    }

    public int used(long now) {
        return now == tick ? used : 0;
    }

    public int waiting(long now) {
        if (now >= 0) discardExpiredHead(now);
        return waiters.size();
    }

    private void rollTick(long now) {
        if (now < tick) {
            waiters.clear();
            used = 0;
            tick = now;
        } else if (now != tick) {
            used = 0;
            tick = now;
        }
    }

    private void enqueue(UUID requester, long now) {
        if (waiters.size() < MAX_WAITERS) waiters.putIfAbsent(requester, now);
    }

    private boolean isHead(UUID requester) {
        Iterator<UUID> it = waiters.keySet().iterator();
        return it.hasNext() && requester.equals(it.next());
    }

    private void discardExpiredHead(long now) {
        Iterator<Map.Entry<UUID, Long>> it = waiters.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> first = it.next();
            long lastSeen = first.getValue();
            if (now < lastSeen || now - lastSeen >= WAITER_TTL_TICKS) it.remove();
            else break;
        }
    }
}
