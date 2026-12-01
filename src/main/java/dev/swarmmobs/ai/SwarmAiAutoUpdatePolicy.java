package dev.swarmmobs.ai;

/** Pure scheduling gates for low-frequency, opt-in active AI refresh. */
public final class SwarmAiAutoUpdatePolicy {
    public static boolean isConfigured(
            boolean swarmMasterEnabled,
            boolean providerEnabled,
            boolean activeStrategyEnabled,
            boolean autoUpdateEnabled
    ) {
        return swarmMasterEnabled && providerEnabled
                && activeStrategyEnabled && autoUpdateEnabled;
    }

    public static boolean isDue(long nowTick, long nextRequestTick) {
        return nextRequestTick == Long.MIN_VALUE || nowTick >= nextRequestTick;
    }

    public static boolean shouldRequest(
            boolean swarmMasterEnabled,
            boolean providerEnabled,
            boolean activeStrategyEnabled,
            boolean autoUpdateEnabled,
            boolean requestInFlight,
            boolean serverHasTime,
            boolean eligibleSwarmPresent,
            long nowTick,
            long nextRequestTick
    ) {
        return isConfigured(
                    swarmMasterEnabled, providerEnabled,
                    activeStrategyEnabled, autoUpdateEnabled
                )
                && !requestInFlight
                && serverHasTime
                && eligibleSwarmPresent
                && isDue(nowTick, nextRequestTick);
    }

    public static long nextRequestTick(long nowTick, int intervalTicks) {
        long now = Math.max(0L, nowTick);
        int interval = Math.max(100, Math.min(2400, intervalTicks));
        return now > Long.MAX_VALUE - interval
                ? Long.MAX_VALUE
                : now + interval;
    }

    private SwarmAiAutoUpdatePolicy() {}
}
