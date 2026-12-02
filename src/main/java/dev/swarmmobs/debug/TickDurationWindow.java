package dev.swarmmobs.debug;

import java.util.Arrays;

/** Bounded tick-duration samples. Caller owns thread confinement. */
public final class TickDurationWindow {
    public record Snapshot(int count, double meanMs, double p95Ms, double maxMs,
                           int over50ms) {}
    private final long[] samples;
    private int next;
    private int count;

    public TickDurationWindow(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        samples = new long[capacity];
    }

    public void add(long nanos) {
        if (nanos < 0) throw new IllegalArgumentException("negative duration");
        samples[next] = nanos;
        next = (next + 1) % samples.length;
        if (count < samples.length) count++;
    }

    public Snapshot snapshot() {
        if (count == 0) return new Snapshot(0, 0, 0, 0, 0);
        long[] sorted = Arrays.copyOf(samples, count);
        Arrays.sort(sorted);
        double sum = 0;
        int over = 0;
        for (long value : sorted) {
            sum += value;
            if (value > 50_000_000L) over++;
        }
        int p95 = (int) Math.ceil(count * 0.95) - 1;
        return new Snapshot(count, sum / count / 1_000_000.0,
                sorted[p95] / 1_000_000.0,
                sorted[count - 1] / 1_000_000.0, over);
    }
}
