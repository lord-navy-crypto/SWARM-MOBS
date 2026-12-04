package dev.swarmmobs.ai;

import java.util.OptionalLong;

/**
 * Single-flight gate for asynchronous AI requests.
 *
 * A reset advances the generation and invalidates every outstanding request.
 * A stale completion can therefore never release a newer request's slot.
 */
public final class SwarmAiRequestGate {
    private long generation;
    private boolean inFlight;

    public synchronized OptionalLong tryBegin() {
        if (inFlight) {
            return OptionalLong.empty();
        }
        inFlight = true;
        return OptionalLong.of(generation);
    }

    public synchronized boolean isCurrent(long requestGeneration) {
        return inFlight && requestGeneration == generation;
    }

    public synchronized void finish(long requestGeneration) {
        if (inFlight && requestGeneration == generation) {
            inFlight = false;
        }
    }

    public synchronized void reset() {
        generation++;
        inFlight = false;
    }

    public synchronized boolean isInFlight() {
        return inFlight;
    }
}
