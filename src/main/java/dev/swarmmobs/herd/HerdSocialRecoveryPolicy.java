package dev.swarmmobs.herd;

/** Bounded, noncombat social recovery for fictional game animals. */
public final class HerdSocialRecoveryPolicy {
    public static final long QUIET_TICKS = 60L;
    public static final long MEMORY_TICKS = 200L;
    public static final long SAMPLE_TICKS = 40L;
    public static final long VISIT_TICKS = 40L;
    public static final double STOP_DISTANCE_SQUARED = 9.0;
    public static final double MAX_DISTANCE_SQUARED = 64.0;

    public static boolean recentAndQuiet(long now, long hurtAt) {
        if (hurtAt < 0 || now < hurtAt) return false;
        long age = now - hurtAt;
        return age >= QUIET_TICKS && age < MEMORY_TICKS;
    }

    public static boolean visitDistance(double squared) {
        return Double.isFinite(squared) && squared > STOP_DISTANCE_SQUARED
                && squared <= MAX_DISTANCE_SQUARED;
    }

    public static long later(long now, long delta) {
        return now > Long.MAX_VALUE - delta ? Long.MAX_VALUE : now + delta;
    }

    private HerdSocialRecoveryPolicy() {}
}
