package dev.swarmmobs.bee;

import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.UUID;

/** Deduplicates sampled nectar-bearing phases without retaining Bee entities. */
public final class BeeNectarObservationMemory {
    public static final int MAX_TRACKED_BEES = 4096;
    private final LinkedHashMap<UUID, Boolean> reported =
            new LinkedHashMap<>(16, .75f, true);

    public boolean claim(UUID bee) {
        Objects.requireNonNull(bee);
        if (reported.put(bee, Boolean.TRUE) != null) return false;
        if (reported.size() > MAX_TRACKED_BEES)
            reported.remove(reported.keySet().iterator().next());
        return true;
    }

    public void clear(UUID bee) {
        reported.remove(Objects.requireNonNull(bee));
    }

    public int size() { return reported.size(); }
}
