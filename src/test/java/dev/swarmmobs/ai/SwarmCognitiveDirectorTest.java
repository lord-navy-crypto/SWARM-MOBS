package dev.swarmmobs.ai;

import dev.swarmmobs.agent.SwarmAgentArchetype;
import dev.swarmmobs.agent.SwarmLocalComposition;
import dev.swarmmobs.agent.SwarmRole;
import dev.swarmmobs.agent.SwarmTaskType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SwarmCognitiveDirectorTest {

    @Test
    void encirclePlanIsScopedToAnActiveLocalGroup() {
        SwarmCognitivePlan plan = SwarmCognitiveDirector.createPlan(
                decision(SwarmStrategyDecision.Mode.ENCIRCLE),
                100L,
                60
        );

        assertTrue(plan.isApplicable(101L, 2));
        assertFalse(plan.isApplicable(101L, 1));
        assertFalse(plan.isApplicable(160L, 2));
        assertTrue(plan.allows(SwarmCognitiveBehavior.TASK_ALLOCATION));
        assertTrue(plan.allows(SwarmCognitiveBehavior.ROLE_SELECTION));
        assertTrue(plan.allows(SwarmCognitiveBehavior.FORMATION_CONTROL));
        assertFalse(plan.allows(SwarmCognitiveBehavior.SEARCH_COVERAGE));
    }

    @Test
    void expiredOrOutOfScopePlansLeaveTaskDemandUnchanged() {
        SwarmCognitivePlan plan = SwarmCognitiveDirector.createPlan(
                decision(SwarmStrategyDecision.Mode.ENCIRCLE),
                100L,
                20
        );

        assertEquals(0.5, SwarmCognitiveDirector.adjustTaskDemand(
                plan, 0.5, SwarmTaskType.FLANK, 110L, 1), 1.0e-9);
        assertEquals(0.5, SwarmCognitiveDirector.adjustTaskDemand(
                plan, 0.5, SwarmTaskType.FLANK, 120L, 2), 1.0e-9);
    }

    @Test
    void validPlanCanAdjustOnlyItsRegisteredTaskAndFormationCapabilities() {
        SwarmCognitivePlan plan = SwarmCognitiveDirector.createPlan(
                decision(SwarmStrategyDecision.Mode.ENCIRCLE),
                100L,
                40
        );

        assertEquals(0.625, SwarmCognitiveDirector.adjustTaskDemand(
                plan, 0.5, SwarmTaskType.FLANK, 110L, 2), 1.0e-9);
        assertEquals(1.2, SwarmCognitiveDirector.multiplier(
                plan, SwarmCognitiveBehavior.FORMATION_CONTROL,
                1.2, 110L, 2), 1.0e-9);
        assertEquals(1.0, SwarmCognitiveDirector.multiplier(
                plan, SwarmCognitiveBehavior.SEARCH_COVERAGE,
                1.3, 110L, 2), 1.0e-9);
    }

    @Test
    void specialistSpeciesRolesRemainAuthoritative() {
        SwarmCognitivePlan plan = SwarmCognitiveDirector.createPlan(
                decision(SwarmStrategyDecision.Mode.CONCENTRATE),
                100L,
                40
        );

        assertEquals(
                SwarmRole.RANGED_SUPPORT,
                SwarmCognitiveDirector.adjustRole(
                        plan,
                        SwarmAgentArchetype.RANGED_SUPPORT,
                        SwarmRole.RANGED_SUPPORT,
                        0,
                        new SwarmLocalComposition(1, 1, 0, 1),
                        110L,
                        2
                )
        );
    }

    @Test
    void baselinePlanHasNoGameplayCapabilities() {
        SwarmCognitivePlan plan = SwarmCognitiveDirector.createPlan(
                decision(SwarmStrategyDecision.Mode.BASELINE),
                100L,
                40
        );

        assertFalse(plan.isApplicable(110L, 20));
        assertTrue(plan.allowedBehaviors().isEmpty());
        assertEquals(1.0, SwarmCognitiveDirector.multiplier(
                plan, SwarmCognitiveBehavior.FORMATION_CONTROL,
                1.4, 110L, 20), 1.0e-9);
    }

    @Test
    void planTtlIsClampedToTwentyFourHundredTicksMaximum() {
        SwarmCognitivePlan plan = SwarmCognitiveDirector.createPlan(
                decision(SwarmStrategyDecision.Mode.SEARCH),
                100L,
                Integer.MAX_VALUE
        );

        assertEquals(2500L, plan.expiresAtTick());
    }

    @Test
    void constructorCannotGrantCapabilitiesOutsideTheRegistry() {
        SwarmCognitivePlan plan = new SwarmCognitivePlan(
                decision(SwarmStrategyDecision.Mode.ENCIRCLE),
                100L,
                200L,
                2,
                java.util.Set.of(SwarmCognitiveBehavior.SEARCH_COVERAGE)
        );

        assertFalse(plan.allows(SwarmCognitiveBehavior.SEARCH_COVERAGE));
    }

    private static SwarmStrategyDecision decision(SwarmStrategyDecision.Mode mode) {
        return new SwarmStrategyDecision(
                mode, 1.2, 1.1, 0.9, 1.3,
                "bounded cognitive plan test", "ollama-test"
        );
    }
}
