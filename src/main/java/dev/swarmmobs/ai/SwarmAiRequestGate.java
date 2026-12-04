package dev.swarmmobs.ai;

import java.util.OptionalLong;

/**
 * Single-flight gate for asynchronous AI requests.
 *
 * Every request receives a unique token. Reset invalidates the active token,
 * and a late completion can never release a newer request's slot.
 */
public final class SwarmAiRequestGate {
    private static final long IDLE = Long.MIN_VALUE;

    private long nextToken;
    private volatile long inFlightToken = IDLE;

    public synchronized OptionalLong tryBegin() {
        if (inFlightToken != IDLE) {
            return OptionalLong.empty();
        }
        long token = ++nextToken;
        if (token == IDLE) {
            token = ++nextToken;
        }
        inFlightToken = token;
        return OptionalLong.of(token);
    }

    public boolean isCurrent(long requestToken) {
        return inFlightToken == requestToken;
    }

    public synchronized void finish(long requestToken) {
        if (inFlightToken == requestToken) {
            inFlightToken = IDLE;
        }
    }

    public synchronized void reset() {
        inFlightToken = IDLE;
        nextToken++;
        if (nextToken == IDLE) {
            nextToken++;
        }
    }

    public boolean isInFlight() {
        return inFlightToken != IDLE;
    }
}
