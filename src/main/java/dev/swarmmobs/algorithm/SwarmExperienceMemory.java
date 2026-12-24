package dev.swarmmobs.algorithm;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bounded online outcome statistics for deterministic, conservative adaptation.
 * Only verified outcomes should be recorded by the runtime adapter.
 */
public final class SwarmExperienceMemory {
    public record Estimate(double successRate, double confidence,
                           long observations, long lastUpdatedTick) {}

    private static final class Entry {
        double successRate;
        long observations;
        long lastUpdatedTick;
        Entry(double initial, long tick) {
            successRate = initial;
            observations = 1;
            lastUpdatedTick = tick;
        }
    }

    private final int capacity;
    private final long ttlTicks;
    private final double learningRate;
    private final LinkedHashMap<Long, Entry> entries =
            new LinkedHashMap<>(16, 0.75f, true);

    public SwarmExperienceMemory(int capacity, long ttlTicks, double learningRate) {
        if (capacity <= 0 || ttlTicks <= 0 || !Double.isFinite(learningRate)
                || learningRate <= 0 || learningRate > 1) {
            throw new IllegalArgumentException("invalid experience memory configuration");
        }
        this.capacity = capacity;
        this.ttlTicks = ttlTicks;
        this.learningRate = learningRate;
    }

    public void recordVerifiedOutcome(long experienceKey, boolean success, long tick) {
        if (tick < 0) throw new IllegalArgumentException("tick must be nonnegative");
        prune(tick);
        Entry entry = entries.get(experienceKey);
        double outcome = success ? 1.0 : 0.0;
        if (entry == null) {
            entry = new Entry(outcome, tick);
            entries.put(experienceKey, entry);
        } else {
            entry.successRate += learningRate * (outcome - entry.successRate);
            entry.lastUpdatedTick = tick;
            entry.observations++;
        }
        while (entries.size() > capacity) {
            Iterator<Long> oldest = entries.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
    }

    public Estimate estimate(long experienceKey, long tick) {
        if (tick < 0) throw new IllegalArgumentException("tick must be nonnegative");
        prune(tick);
        Entry entry = entries.get(experienceKey);
        if (entry == null) return null;
        double ageConfidence = Math.max(0.0, 1.0
                - (double) (tick - entry.lastUpdatedTick) / ttlTicks);
        double sampleConfidence = Math.min(1.0, entry.observations / 8.0);
        return new Estimate(entry.successRate, ageConfidence * sampleConfidence,
                entry.observations, entry.lastUpdatedTick);
    }

    public int size(long tick) {
        prune(tick);
        return entries.size();
    }

    public void clear() {
        entries.clear();
    }

    private void prune(long tick) {
        entries.entrySet().removeIf(entry -> tick - entry.getValue().lastUpdatedTick >= ttlTicks);
    }
}
