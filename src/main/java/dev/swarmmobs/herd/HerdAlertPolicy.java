package dev.swarmmobs.herd;

/** Pure gate for optional Minecraft livestock alerts. */
public final class HerdAlertPolicy {
    public static final long SAMPLE_INTERVAL = 20L;

    public static boolean due(long now, long nextSample) {
        return now >= 0 && now >= nextSample;
    }

    public static long nextSample(long now) {
        return now > Long.MAX_VALUE - SAMPLE_INTERVAL
                ? Long.MAX_VALUE : now + SAMPLE_INTERVAL;
    }

    public static boolean observable(boolean sameType, boolean alive,
            boolean visible, boolean hurtOrBurning) {
        return sameType && alive && visible && hurtOrBurning;
    }

    private HerdAlertPolicy() {}
}
