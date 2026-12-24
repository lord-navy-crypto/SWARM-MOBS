package dev.swarmmobs.algorithm;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bounded, expiring local traversability memory. Keys are caller-defined coarse
 * local-cell identifiers; this class never loads chunks or reads world state.
 * All access is expected on the owning logical server thread.
 */
public final class SwarmLocalEnvironmentMemory {
    public enum Traversability { CLEAR, BLOCKED, UNSUPPORTED, HAZARDOUS, UNKNOWN }

    public record Observation(Traversability state, double confidence,
                              long observedAtTick, long expiresAtTick) {}

    private final int capacity;
    private final long ttlTicks;
    private final LinkedHashMap<Long, Observation> observations =
            new LinkedHashMap<>(16, 0.75f, true);

    public SwarmLocalEnvironmentMemory(int capacity, long ttlTicks) {
        if (capacity <= 0 || ttlTicks <= 0) {
            throw new IllegalArgumentException("capacity and TTL must be positive");
        }
        this.capacity = capacity;
        this.ttlTicks = ttlTicks;
    }

    public void observe(long cellKey, Traversability state, double confidence, long tick) {
        if (state == null || !Double.isFinite(confidence) || confidence < 0 || confidence > 1
                || tick < 0) {
            throw new IllegalArgumentException("invalid environment observation");
        }
        prune(tick);
        observations.put(cellKey, new Observation(state, confidence, tick, safeAdd(tick, ttlTicks)));
        while (observations.size() > capacity) {
            Iterator<Long> oldest = observations.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
    }

    public Observation get(long cellKey, long tick) {
        if (tick < 0) throw new IllegalArgumentException("tick must be nonnegative");
        prune(tick);
        Observation value = observations.get(cellKey);
        if (value == null) return null;
        long age = tick - value.observedAtTick();
        double decayed = value.confidence() * Math.max(0.0, 1.0 - (double) age / ttlTicks);
        return new Observation(value.state(), decayed, value.observedAtTick(), value.expiresAtTick());
    }

    public void invalidate(long cellKey) {
        observations.remove(cellKey);
    }

    public int size(long tick) {
        prune(tick);
        return observations.size();
    }

    public void clear() {
        observations.clear();
    }

    private void prune(long tick) {
        observations.entrySet().removeIf(entry -> entry.getValue().expiresAtTick() <= tick);
    }

    private static long safeAdd(long a, long b) {
        return Long.MAX_VALUE - a < b ? Long.MAX_VALUE : a + b;
    }
}
