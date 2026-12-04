package dev.swarmmobs.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SwarmAiRequestGateTest {

    @Test
    void onlyOneRequestMayBeInFlight() {
        SwarmAiRequestGate gate = new SwarmAiRequestGate();

        long generation = gate.tryBegin().orElseThrow();

        assertTrue(gate.isInFlight());
        assertTrue(gate.isCurrent(generation));
        assertTrue(gate.tryBegin().isEmpty());
    }

    @Test
    void resetInvalidatesOutstandingRequestAndAllowsANewOne() {
        SwarmAiRequestGate gate = new SwarmAiRequestGate();
        long staleGeneration = gate.tryBegin().orElseThrow();

        gate.reset();

        assertFalse(gate.isInFlight());
        assertFalse(gate.isCurrent(staleGeneration));

        long currentGeneration = gate.tryBegin().orElseThrow();
        assertNotEquals(staleGeneration, currentGeneration);
        assertTrue(gate.isCurrent(currentGeneration));
    }

    @Test
    void staleCompletionCannotReleaseNewRequestsSlot() {
        SwarmAiRequestGate gate = new SwarmAiRequestGate();
        long staleGeneration = gate.tryBegin().orElseThrow();

        gate.reset();
        long currentGeneration = gate.tryBegin().orElseThrow();

        gate.finish(staleGeneration);

        assertTrue(gate.isInFlight());
        assertTrue(gate.isCurrent(currentGeneration));

        gate.finish(currentGeneration);
        assertFalse(gate.isInFlight());
    }

    @Test
    void finishingCurrentRequestAllowsAnotherRequest() {
        SwarmAiRequestGate gate = new SwarmAiRequestGate();
        long firstGeneration = gate.tryBegin().orElseThrow();

        gate.finish(firstGeneration);

        assertFalse(gate.isInFlight());
        assertTrue(gate.tryBegin().isPresent());
    }

    @Test
    void completedRequestCannotReleaseTheNextRequestsSlot() {
        SwarmAiRequestGate gate = new SwarmAiRequestGate();
        long completedToken = gate.tryBegin().orElseThrow();
        gate.finish(completedToken);

        long nextToken = gate.tryBegin().orElseThrow();
        assertNotEquals(completedToken, nextToken);

        gate.finish(completedToken);

        assertTrue(gate.isInFlight());
        assertTrue(gate.isCurrent(nextToken));
        gate.finish(nextToken);
        assertFalse(gate.isInFlight());
    }

}
