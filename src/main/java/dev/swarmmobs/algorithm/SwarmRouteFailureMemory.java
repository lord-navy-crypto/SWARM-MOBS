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

    private static final long RETENTION_TICKS = FAILURE_WINDOW_TICKS * 3;
    private static final long PRUNE_INTERVAL_TICKS = 20;
    private static final SwarmRouteFailureCause[] CAUSES = SwarmRouteFailureCause.values();
    private long lastPruneTick = Long.MIN_VALUE;

    private record Key(long positionKey, SwarmRouteFailureCause cause) {}
    private record Failure(int count, long lastFailureTick) {}

    private final LinkedHashMap<Key, Failure> failures =
            new LinkedHashMap<>(16, 0.75f, true);

    public void reportFailure(SwarmRouteFailureCause cause, long positionKey, long now) {
        Objects.requireNonNull(cause, "route failure cause");
        if (now < 0) throw new IllegalArgumentException("invalid route failure");
        pruneOccasionally(now);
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
        for (SwarmRouteFailureCause cause : CAUSES) {
            if (shouldAvoid(cause, positionKey, now, threshold, memoryTicks)) return true;
        }
        return false;
    }

    public boolean shouldAvoid(SwarmRouteFailureCause cause, long positionKey,
            long now, int threshold, long memoryTicks) {
        if (cause == null || now < 0 || threshold < 1 || memoryTicks < 1) return false;
        pruneOccasionally(now);
        Failure failure = activeFailure(new Key(positionKey, cause), now);
        if (failure == null) return false;
        return failure.count() >= threshold
                && now - failure.lastFailureTick() < memoryTicks;
    }

    /** A native command acceptance clears only prior command-rejection evidence. */
    public void reportCommandAccepted(long positionKey) {
        failures.remove(new Key(positionKey, SwarmRouteFailureCause.NAVIGATION_COMMAND_REJECTED));
    }

    /** A feasible probe clears only earlier path-query rejection evidence. */
    public void reportPathEvidenceAccepted(long positionKey) {
        failures.remove(new Key(positionKey, SwarmRouteFailureCause.PATH_EVIDENCE_REJECTED));
    }

    /** A physically reached waypoint clears every failure source for this cell. */
    public void reportSuccess(long positionKey) {
        for (SwarmRouteFailureCause cause : CAUSES) failures.remove(new Key(positionKey, cause));
    }

    /** Sum of independently tracked failures at this cell, for diagnostics/tests. */
    public int failureCount(long positionKey, long now) {
        int total = 0;
        for (SwarmRouteFailureCause cause : CAUSES) {
            total += failureCount(cause, positionKey, now);
        }
        return total;
    }

    public int failureCount(SwarmRouteFailureCause cause, long positionKey, long now) {
        if (cause == null || now < 0) return 0;
        pruneOccasionally(now);
        Failure failure = activeFailure(new Key(positionKey, cause), now);
        return failure == null ? 0 : failure.count();
    }

    public int size(long now) {
        if (now < 0) return 0;
        pruneExpired(now);
        int active = 0;
        for (Failure failure : failures.values()) {
            if (now >= failure.lastFailureTick()) active++;
        }
        return active;
    }

    // Individual lookups enforce exact expiry, even between cleanup passes.
    // An out-of-order sample must never delete more recent evidence.
    private Failure activeFailure(Key key, long now) {
        Failure failure = failures.get(key);
        if (failure == null || now < failure.lastFailureTick()) return null;
        if (now - failure.lastFailureTick() > RETENTION_TICKS) {
            failures.remove(key);
            return null;
        }
        return failure;
    }

    private void pruneOccasionally(long now) {
        if (lastPruneTick == Long.MIN_VALUE
                || (now >= lastPruneTick && now - lastPruneTick >= PRUNE_INTERVAL_TICKS)) {
            pruneExpired(now);
            lastPruneTick = now;
        }
    }

    private void pruneExpired(long now) {
        failures.entrySet().removeIf(entry ->
                now >= entry.getValue().lastFailureTick()
                        && now - entry.getValue().lastFailureTick() > RETENTION_TICKS);
    }

    private void trim() {
        while (failures.size() > MAX_ENTRIES) {
            failures.remove(failures.keySet().iterator().next());
        }
    }
}
