package dev.swarmmobs.herd;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Bounded transient alert signals; no entity or attacker references are retained. */
public final class HerdAlertSignals {
    public static final int MAX_SIGNALS = 4096;
    private final Map<UUID, Long> expiresAt = new LinkedHashMap<>();

    public void publish(UUID entity, long now, long ttl) {
        if (entity == null || now < 0 || ttl <= 0) return;
        long expiry = now > Long.MAX_VALUE - ttl ? Long.MAX_VALUE : now + ttl;
        expiresAt.remove(entity);
        expiresAt.put(entity, expiry);
        if (expiresAt.size() > MAX_SIGNALS)
            expiresAt.remove(expiresAt.keySet().iterator().next());
    }

    public boolean isActive(UUID entity, long now) {
        if (entity == null || now < 0) return false;
        Long expiry = expiresAt.get(entity);
        if (expiry == null) return false;
        if (now >= expiry || now < 0) {
            expiresAt.remove(entity);
            return false;
        }
        return true;
    }

    public int size(long now) {
        if (now < 0) return 0;
        Iterator<Map.Entry<UUID, Long>> it = expiresAt.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() <= now) it.remove();
        }
        return expiresAt.size();
    }
}
