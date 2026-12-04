package dev.swarmmobs.herd;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Species-indexed transient event window. Rebuilds only at changes or deadlines. */
public final class HerdIncidentWindow<S> {
    public static final int MAX_INCIDENTS = 4096;
    private record Incident<S>(S species, long tick) {}
    private final Map<UUID, Incident<S>> incidents = new LinkedHashMap<>();
    private final Set<S> recoverable = new HashSet<>();
    private long lastNow = -1L;
    private long nextRefresh;
    private boolean dirty = true;

    public void record(UUID id, S species, long now) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(species);
        if (now < 0) return;
        observeClock(now);
        incidents.remove(id);
        incidents.put(id, new Incident<>(species, now));
        if (incidents.size() > MAX_INCIDENTS)
            incidents.remove(incidents.keySet().iterator().next());
        dirty = true;
    }

    public long lastHurt(UUID id, long now) {
        if (now < 0) return -1L;
        refresh(now);
        Incident<S> event = incidents.get(id);
        return event == null ? -1L : event.tick();
    }

    public boolean hasRecoverable(S species, long now) {
        if (now < 0) return false;
        refresh(now);
        return recoverable.contains(species);
    }

    public int size(long now) {
        if (now < 0) return 0;
        refresh(now);
        return incidents.size();
    }

    private void observeClock(long now) {
        if (now < lastNow) {
            incidents.clear();
            recoverable.clear();
            dirty = true;
        }
        lastNow = now;
    }

    private void refresh(long now) {
        observeClock(now);
        if (!dirty && now < nextRefresh) return;
        recoverable.clear();
        nextRefresh = Long.MAX_VALUE;
        Iterator<Incident<S>> it = incidents.values().iterator();
        while (it.hasNext()) {
            Incident<S> event = it.next();
            long age = now - event.tick();
            if (age >= HerdSocialRecoveryPolicy.MEMORY_TICKS) {
                it.remove();
                continue;
            }
            if (age >= HerdSocialRecoveryPolicy.QUIET_TICKS) {
                recoverable.add(event.species());
                nextRefresh = Math.min(nextRefresh, HerdSocialRecoveryPolicy.later(
                        event.tick(), HerdSocialRecoveryPolicy.MEMORY_TICKS));
            } else {
                nextRefresh = Math.min(nextRefresh, HerdSocialRecoveryPolicy.later(
                        event.tick(), HerdSocialRecoveryPolicy.QUIET_TICKS));
            }
        }
        dirty = false;
    }
}
