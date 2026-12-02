package dev.swarmmobs.herd;

/** Small deterministic token budget, owned by one logical server dimension. */
public final class HerdQueryBudget {
    public static final int DEFAULT_MAX_PER_TICK = 8;
    private final int maximum;
    private long tick = -1L;
    private int used;

    public HerdQueryBudget(int maximum) {
        if (maximum < 1) throw new IllegalArgumentException("maximum must be positive");
        this.maximum = maximum;
    }

    public boolean tryAcquire(long now) {
        if (now < 0) return false;
        if (now != tick) {
            tick = now;
            used = 0;
        }
        if (used >= maximum) return false;
        used++;
        return true;
    }

    public int used(long now) {
        return now == tick ? used : 0;
    }
}
