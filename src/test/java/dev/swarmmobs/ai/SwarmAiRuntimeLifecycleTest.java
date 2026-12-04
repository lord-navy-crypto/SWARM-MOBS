package dev.swarmmobs.ai;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SwarmAiRuntimeLifecycleTest {
    private static final String DIMENSION = "test:overworld";

    @AfterEach
    void resetState() {
        SwarmAiRuntimeLifecycle.resetAiState();
    }

    @Test
    void serverStopReturnsOptionalAiStateToDeterministicBaseline() {
        SwarmAiActiveState.consider(DIMENSION,
                new SwarmStrategyDecision(
                        SwarmStrategyDecision.Mode.ENCIRCLE,
                        1.2,
                        1.1,
                        0.9,
                        1.3,
                        "test strategy",
                        "ollama-test"
                ),
                400L,
                200,
                20
        );
        long sequence = SwarmAiShadowState.begin(400L);
        SwarmAiShadowState.complete(
                sequence,
                new SwarmStrategyDecision(
                        SwarmStrategyDecision.Mode.ENCIRCLE,
                        1.2,
                        1.1,
                        0.9,
                        1.3,
                        "test strategy",
                        "ollama-test"
                ),
                42L
        );

        assertTrue(SwarmAiActiveState.snapshot(DIMENSION,410L).active());
        assertEquals(SwarmAiShadowState.Status.SUCCESS, SwarmAiShadowState.snapshot().status());

        SwarmAiRuntimeLifecycle.resetAiState();

        var active = SwarmAiActiveState.snapshot(DIMENSION,1L);
        var shadow = SwarmAiShadowState.snapshot();
        assertFalse(active.active());
        assertEquals(1.0, active.formationRadiusMultiplier(), 1.0e-9);
        assertEquals(SwarmAiShadowState.Status.IDLE, shadow.status());
        assertEquals(0L, shadow.requestSequence());
        assertEquals(0L, shadow.completedSequence());
        assertEquals(Long.MIN_VALUE, shadow.lastRequestGameTick());
        assertEquals(0L, shadow.lastLatencyMs());
        assertEquals(0L, shadow.successCount());
        assertEquals(0L, shadow.fallbackCount());
        assertEquals(0L, shadow.errorCount());
        assertEquals("none", shadow.lastDecision().providerId());
        assertEquals("", shadow.lastError());
        assertFalse(SwarmAiShadowService.requestInFlight());
    }
}
