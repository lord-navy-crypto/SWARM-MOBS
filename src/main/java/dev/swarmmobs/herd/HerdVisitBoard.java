package dev.swarmmobs.herd;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Admission for optional calm social visits, confined to the game server thread. */
public final class HerdVisitBoard {
    public static final int MAX_PER_PEER = 2;
    public static final int MAX_VISITS = 256;
    private record Visit(UUID peer, long until) {}
    private final Map<UUID, Visit> visits = new HashMap<>();
    private final Map<UUID, Integer> peerCounts = new HashMap<>();
    private long lastPruned = -1L;

    public boolean available(UUID visitor, UUID peer, long now) {
        if (visitor == null || peer == null || visitor.equals(peer) || now < 0) return false;
        prune(now);
        Visit old = visits.get(visitor);
        if (old != null) return old.peer().equals(peer);
        return visits.size() < MAX_VISITS && peerCounts.getOrDefault(peer, 0) < MAX_PER_PEER;
    }

    public boolean claim(UUID visitor, UUID peer, long now) {
        if (!available(visitor, peer, now)) return false;
        if (visits.containsKey(visitor)) return true;
        visits.put(visitor, new Visit(peer, HerdSocialRecoveryPolicy.later(
                now, HerdSocialRecoveryPolicy.VISIT_TICKS)));
        peerCounts.merge(peer, 1, Integer::sum);
        return true;
    }

    public void release(UUID visitor, UUID peer) {
        Visit old = visits.get(visitor);
        if (old == null || !old.peer().equals(peer)) return;
        visits.remove(visitor);
        decrement(peer);
    }

    public int size(long now) {
        prune(now);
        return visits.size();
    }

    private void prune(long now) {
        if (now < 0 || now == lastPruned) return;
        if (now < lastPruned) {
            visits.clear();
            peerCounts.clear();
        } else {
            Iterator<Visit> it = visits.values().iterator();
            while (it.hasNext()) {
                Visit visit = it.next();
                if (visit.until() <= now) {
                    decrement(visit.peer());
                    it.remove();
                }
            }
        }
        lastPruned = now;
    }

    private void decrement(UUID peer) {
        int count = peerCounts.getOrDefault(peer, 0);
        if (count <= 1) peerCounts.remove(peer);
        else peerCounts.put(peer, count - 1);
    }
}
