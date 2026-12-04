package dev.swarmmobs.ai;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SwarmAiActiveStateTest {
    private static final String DIMENSION = "test:overworld";

    @AfterEach
    void clearState() {
        SwarmAiActiveState.clear();
    }

    @Test
    void acceptedStrategyExpiresBackToDeterministicMultipliers() {
        SwarmAiActiveState.consider(DIMENSION,
                decision(SwarmStrategyDecision.Mode.ENCIRCLE, 1.2, 1.1, 0.9, 1.3),
                100L,
                40,
                10
        );

        var active = SwarmAiActiveState.snapshot(DIMENSION,120L);
        assertTrue(active.active());
        assertEquals(1.2, active.formationRadiusMultiplier(), 1.0e-9);
        assertEquals(SwarmStrategyDecision.Mode.ENCIRCLE, active.plan().mode());
        assertTrue(active.plan().isApplicable(120L, 2));

        var expired = SwarmAiActiveState.snapshot(DIMENSION,140L);
        assertFalse(expired.active());
        assertFalse(expired.plan().isApplicable(140L, 2));
        assertEquals(1.0, expired.formationRadiusMultiplier(), 1.0e-9);
        assertEquals(1.0, expired.separationMultiplier(), 1.0e-9);
        assertEquals(1.0, expired.cohesionMultiplier(), 1.0e-9);
        assertEquals(1.0, expired.searchRadiusMultiplier(), 1.0e-9);
    }

    @Test
    void differentModeWaitsUntilMinimumHoldCompletes() {
        SwarmAiActiveState.consider(DIMENSION,
                decision(SwarmStrategyDecision.Mode.ENCIRCLE, 1.2, 1.0, 1.0, 1.0),
                100L,
                100,
                30
        );
        SwarmAiActiveState.consider(DIMENSION,
                decision(SwarmStrategyDecision.Mode.CONCENTRATE, 0.8, 1.0, 1.2, 1.0),
                110L,
                100,
                30
        );

        var held = SwarmAiActiveState.snapshot(DIMENSION,120L);
        assertEquals(SwarmStrategyDecision.Mode.ENCIRCLE, held.decision().mode());
        assertNotNull(held.pendingDecision());
        assertEquals(SwarmStrategyDecision.Mode.CONCENTRATE, held.pendingDecision().mode());

        var promoted = SwarmAiActiveState.snapshot(DIMENSION,130L);
        assertEquals(SwarmStrategyDecision.Mode.CONCENTRATE, promoted.decision().mode());
        assertNull(promoted.pendingDecision());
    }

    @Test
    void sameModeMayRefreshWithinHoldWindow() {
        SwarmAiActiveState.consider(DIMENSION,
                decision(SwarmStrategyDecision.Mode.ENCIRCLE, 1.1, 1.0, 1.0, 1.0),
                100L,
                40,
                30
        );
        SwarmAiActiveState.consider(DIMENSION,
                decision(SwarmStrategyDecision.Mode.ENCIRCLE, 1.3, 1.0, 1.0, 1.0),
                110L,
                40,
                30
        );

        var active = SwarmAiActiveState.snapshot(DIMENSION,120L);
        assertEquals(SwarmStrategyDecision.Mode.ENCIRCLE, active.decision().mode());
        assertEquals(1.3, active.formationRadiusMultiplier(), 1.0e-9);
        assertEquals(150L, active.expiresTick());
    }

    @Test
    void modelBaselineRecommendationClearsPreviouslyActiveOverlay() {
        SwarmAiActiveState.consider(DIMENSION,
                decision(SwarmStrategyDecision.Mode.ENCIRCLE, 1.2, 1.0, 1.0, 1.0),
                100L,
                100,
                20
        );
        SwarmAiActiveState.consider(DIMENSION,
                decision(SwarmStrategyDecision.Mode.BASELINE, 1.0, 1.0, 1.0, 1.0),
                110L,
                100,
                20
        );

        assertFalse(SwarmAiActiveState.snapshot(DIMENSION,110L).active());
    }

    @Test
    void deterministicFallbackIsNeverActivated() {
        SwarmAiActiveState.consider(DIMENSION,
                SwarmStrategyDecision.baseline(
                        "deterministic-fallback",
                        "provider unavailable"
                ),
                100L,
                100,
                20
        );

        assertFalse(SwarmAiActiveState.snapshot(DIMENSION,100L).active());
    }

    @Test
    void activeStrategiesAreIsolatedBetweenDimensions() {
        SwarmAiActiveState.consider(
                "test:overworld",
                decision(SwarmStrategyDecision.Mode.ENCIRCLE, 1.2, 1.0, 1.0, 1.0),
                100L, 100, 10
        );
        SwarmAiActiveState.consider(
                "test:the_nether",
                decision(SwarmStrategyDecision.Mode.CONCENTRATE, 0.8, 1.0, 1.2, 1.0),
                100L, 100, 10
        );

        var overworld = SwarmAiActiveState.snapshot("test:overworld", 110L);
        var nether = SwarmAiActiveState.snapshot("test:the_nether", 110L);

        assertEquals(SwarmStrategyDecision.Mode.ENCIRCLE, overworld.decision().mode());
        assertEquals(SwarmStrategyDecision.Mode.CONCENTRATE, nether.decision().mode());

        SwarmAiActiveState.clear("test:overworld");

        assertFalse(SwarmAiActiveState.snapshot("test:overworld", 110L).active());
        assertTrue(SwarmAiActiveState.snapshot("test:the_nether", 110L).active());
    }

    private static SwarmStrategyDecision decision(
            SwarmStrategyDecision.Mode mode,
            double formation,
            double separation,
            double cohesion,
            double search
    ) {
        return new SwarmStrategyDecision(
                mode,
                formation,
                separation,
                cohesion,
                search,
                "test",
                "ollama-test"
        );
    }
}
