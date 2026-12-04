package dev.swarmmobs.algorithm;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * One logical-server-level path-evidence budget.
 *
 * Reservations are atomic per local planning episode: a denied request must
 * defer the entire episode, never treat unmeasured paths as reachable or
 * unreachable. The waiting queue protects the oldest request's required
 * tokens while allowing other agents to use spare capacity in the same tick.
 * All calls happen on the Minecraft logical server thread.
 */
public final class SwarmPathQueryBudget {
    private static final long WAITING_TIMEOUT_TICKS = 40L;
    public static final int MAX_WAITERS = 4096;

    public record Snapshot(int tokenLimit, int reservedTokens, int waiters,
                           long reservationsGranted, long reservationsDeferred) {}

    private record WaitingRequest(long lastRequestTick, int requiredTokens) {}

    private long currentTick = Long.MIN_VALUE;
    private int remainingTokens;
    private int usedTokens;
    private int tokenLimit;
    private long granted;
    private long deferred;
    private final LinkedHashMap<UUID, WaitingRequest> waiting = new LinkedHashMap<>();

    public boolean tryReserve(UUID requester, long tick, int requestedTokens, int maxTokensPerTick) {
        if (requester == null || tick < 0 || requestedTokens < 0 || maxTokensPerTick < 0) {
            throw new IllegalArgumentException("Invalid path evidence reservation");
        }

        refresh(tick, maxTokensPerTick);
        if (requestedTokens == 0) {
            // A completed/no-op planning episode must not leave an obsolete
            // reservation at the head of the FIFO queue.
            waiting.remove(requester);
            return true;
        }
        if (requestedTokens > tokenLimit) {
            // A request larger than the current cap can never be granted.
            // Remove any older reservation so it cannot protect impossible
            // tokens and block the rest of the queue.
            waiting.remove(requester);
            deferred++;
            return false;
        }

        // Reserve the oldest waiting agent's full cost, even if that agent's
        // GoalSelector happens to tick later. Remaining tokens may still be
        // used by other mobs so a temporarily absent head cannot stall a tick.
        Map.Entry<UUID, WaitingRequest> first = waiting.isEmpty()
                ? null : waiting.entrySet().iterator().next();
        int protectedTokens = first != null && !first.getKey().equals(requester)
                ? first.getValue().requiredTokens()
                : 0;
        // Subtract before comparing: requestedTokens + protectedTokens can
        // overflow an int when the configured budget is exceptionally large.
        if (remainingTokens < requestedTokens
                || remainingTokens - requestedTokens < protectedTokens) {
            enqueue(requester, tick, requestedTokens);
            deferred++;
            return false;
        }

        remainingTokens -= requestedTokens;
        usedTokens += requestedTokens;
        waiting.remove(requester);
        granted++;
        return true;
    }

    /**
     * A mob no longer needing path evidence must release any queued demand.
     * This prevents obsolete requests from protecting unused tokens while
     * another mob is waiting for a legitimate obstacle/recovery query.
     */
    public void cancel(UUID requester) {
        if (requester != null) {
            waiting.remove(requester);
        }
    }

    public Snapshot snapshot(long tick, int maxTokensPerTick) {
        refresh(tick, maxTokensPerTick);
        return new Snapshot(tokenLimit, usedTokens, waiting.size(), granted, deferred);
    }

    private void enqueue(UUID requester, long tick, int requestedTokens) {
        // put() refreshes the last-request tick without changing the existing
        // insertion order, preserving FIFO priority for an active waiter.
        if (waiting.containsKey(requester)) {
            waiting.put(requester, new WaitingRequest(tick, requestedTokens));
        } else if (waiting.size() < MAX_WAITERS) {
            waiting.put(requester, new WaitingRequest(tick, requestedTokens));
        }
        // At capacity, deny without retaining another UUID. Deferred metrics
        // still record the denied request and the queue remains memory-bounded.
    }

    private void refresh(long tick, int maxTokensPerTick) {
        if (tick < 0 || maxTokensPerTick < 0) {
            throw new IllegalArgumentException("Invalid path evidence budget clock or cap");
        }
        int cap = maxTokensPerTick;
        if (tick != currentTick) {
            currentTick = tick;
            remainingTokens = cap;
            usedTokens = 0;
            tokenLimit = cap;
            pruneWaiting(tick, cap);
        } else if (cap != tokenLimit) {
            // Mid-tick config changes must not give back spent tokens. Requests
            // that can no longer fit are removed immediately rather than
            // protecting a token reservation that the new cap cannot satisfy.
            tokenLimit = cap;
            remainingTokens = Math.max(0, cap - usedTokens);
            pruneWaiting(tick, cap);
        }
    }

    private void pruneWaiting(long tick, int cap) {
        Iterator<Map.Entry<UUID, WaitingRequest>> iterator = waiting.entrySet().iterator();
        while (iterator.hasNext()) {
            WaitingRequest request = iterator.next().getValue();
            if (tick < request.lastRequestTick()
                    || tick - request.lastRequestTick() > WAITING_TIMEOUT_TICKS
                    || request.requiredTokens() > cap) {
                iterator.remove();
            }
        }
    }
}
