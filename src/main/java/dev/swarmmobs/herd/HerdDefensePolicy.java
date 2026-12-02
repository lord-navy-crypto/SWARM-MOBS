package dev.swarmmobs.herd;

/** Eligibility for a small, immediate fictional Minecraft damage response. */
public final class HerdDefensePolicy {
    public static final long COOLDOWN_TICKS = 40L;
    public static final double MAX_DISTANCE_SQUARED = 4.0;

    public static boolean eligible(boolean adult, boolean alive, boolean directHit,
            boolean eligibleOther, double distanceSquared, long now, long nextAllowed) {
        return adult && alive && directHit && eligibleOther
                && Double.isFinite(distanceSquared) && distanceSquared >= 0
                && distanceSquared <= MAX_DISTANCE_SQUARED
                && now >= 0 && now >= nextAllowed;
    }

    public static long nextAllowed(long now) {
        return now > Long.MAX_VALUE - COOLDOWN_TICKS
                ? Long.MAX_VALUE : now + COOLDOWN_TICKS;
    }

    private HerdDefensePolicy() {}
}
