package dev.swarmmobs.algorithm;

import java.util.LinkedHashMap;
import java.util.Objects;

/**
 * Bounded, short-lived stigmergic memory of locally rejected navigation cells.
 * Evidence is kept separate by source: a rejected path query and a rejected
 * PathNavigation command must not combine into a false repeated-failure signal.
 * It remembers only positions already tested by Minecraft navigation; it
 * never discovers terrain or forces a chunk to load.
 */
public final class SwarmRouteFailureMemory {
    public static final int MAX_ENTRIES = 2048;
    public static final long FAILURE_WINDOW_TICKS = 80L;

    private record Key(long positionKey, SwarmRouteFailureCause cause) {}
    private record Failure(int count, long lastFailureTick) {}

    private final LinkedHashMap<Key, Failure> failures =
            new LinkedHashMap<>(16, 0.75f, true);

    public void reportFailure(SwarmRouteFailureCause cause, long positionKey, long now) {
        Objects.requireNonNull(cause, "route failure cause");
        if (now < 0) throw new IllegalArgumentException("invalid route failure");
        prune(now);
        Key key = new Key(positionKey, cause);
        Failure previous = failures.get(key);
        if (previous != null && now <= previous.lastFailureTick()) return;
        int count = previous != null
                && now - previous.lastFailureTick() <= FAILURE_WINDOW_TICKS
                ? Math.min(8, previous.count() + 1) : 1;
        failures.put(key, new Failure(count, now));
        trim();
    }

    /** True when any independently repeated failure source rejects this cell. */
    public boolean shouldAvoid(long positionKey, long now,
            int threshold, long memoryTicks) {
        for (SwarmRouteFailureCause cause : SwarmRouteFailureCause.values()) {
            if (shouldAvoid(cause, positionKey, now, threshold, memoryTicks)) return true;
        }
        return false;
    }

    public boolean shouldAvoid(SwarmRouteFailureCause cause, long positionKey,
            long now, int threshold, long memoryTicks) {
        if (cause == null || now < 0 || threshold < 1 || memoryTicks < 1) return false;
        prune(now);
        Failure failure = failures.get(new Key(positionKey, cause));
        if (failure == null || now < failure.lastFailureTick()) return false;
        return failure.count() >= threshold
                && now - failure.lastFailureTick() < memoryTicks;
    }

    /** A successful route clears every failure source for this species and cell. */
    public void reportSuccess(long positionKey) {
        failures.keySet().removeIf(key -> key.positionKey() == positionKey);
    }

    /** Sum of independently tracked failures at this cell, for diagnostics/tests. */
    public int failureCount(long positionKey, long now) {
        int total = 0;
        for (SwarmRouteFailureCause cause : SwarmRouteFailureCause.values()) {
            total += failureCount(cause, positionKey, now);
        }
        return total;
    }

    public int failureCount(SwarmRouteFailureCause cause, long positionKey, long now) {
        if (cause == null || now < 0) return 0;
        prune(now);
        Failure failure = failures.get(new Key(positionKey, cause));
        return failure == null ? 0 : failure.count();
    }

    public int size(long now) {
        if (now >= 0) prune(now);
        return failures.size();
    }

    private void prune(long now) {
        failures.entrySet().removeIf(entry ->
                now < entry.getValue().lastFailureTick()
                        || now - entry.getValue().lastFailureTick() > FAILURE_WINDOW_TICKS * 3);
    }

    private void trim() {
        while (failures.size() > MAX_ENTRIES) {
            failures.remove(failures.keySet().iterator().next());
        }
    }
}
