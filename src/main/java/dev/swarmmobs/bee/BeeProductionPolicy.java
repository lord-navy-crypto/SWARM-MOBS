package dev.swarmmobs.bee;

/** Mutually exclusive vanilla game manufacturing decisions. */
public final class BeeProductionPolicy {
    public static final int RETAINED_HONEY = 1;
    public enum Action { NONE, EXPAND, HONEYCOMB }

    public static Action choose(boolean growthEnabled, boolean productionEnabled,
            int occupants, int capacity, int honey, int fullHoney) {
        if (capacity < 1 || occupants < 0 || honey < 0
                || fullHoney <= RETAINED_HONEY || honey > fullHoney)
            throw new IllegalArgumentException("invalid hive readings");
        if (honey != fullHoney) return Action.NONE;
        if (occupants >= capacity)
            return growthEnabled ? Action.EXPAND : Action.NONE;
        return productionEnabled ? Action.HONEYCOMB : Action.NONE;
    }

    private BeeProductionPolicy() {}
}
