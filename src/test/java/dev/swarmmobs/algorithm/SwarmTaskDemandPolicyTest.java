package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmTaskType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SwarmTaskDemandPolicyTest {
    @Test
    void engineeringAndMaterialDemandAreZeroWhenNoBlockedRouteNeedsEngineering() {
        var signals = new SwarmTaskDemandPolicy.Signals(
                false, false, false, false, false, false, 0.95);

        assertEquals(0.0, SwarmTaskDemandPolicy.demand(SwarmTaskType.ENGINEERING, signals));
        assertEquals(0.0, SwarmTaskDemandPolicy.demand(SwarmTaskType.MATERIAL, signals));
    }

    @Test
    void blockedRouteCanStillRequestEngineeringAndMaterialWhenFeatureIsEnabled() {
        var withoutMaterial = new SwarmTaskDemandPolicy.Signals(
                false, true, false, false, false, false, 0.95);
        var withMaterial = new SwarmTaskDemandPolicy.Signals(
                false, true, true, false, false, false, 0.95);

        assertEquals(1.0, SwarmTaskDemandPolicy.demand(SwarmTaskType.ENGINEERING, withoutMaterial));
        assertEquals(0.90, SwarmTaskDemandPolicy.demand(SwarmTaskType.MATERIAL, withoutMaterial));
        assertEquals(0.35, SwarmTaskDemandPolicy.demand(SwarmTaskType.MATERIAL, withMaterial));
    }

    @Test
    void combatTasksRemainAvailableWhenEngineeringDemandIsZero() {
        var signals = new SwarmTaskDemandPolicy.Signals(
                false, false, false, false, false, false, 0.95);

        assertEquals(0.90, SwarmTaskDemandPolicy.demand(SwarmTaskType.FLANK, signals));
        assertEquals(0.90, SwarmTaskDemandPolicy.demand(SwarmTaskType.BREACH, signals));
        assertEquals(0.95, SwarmTaskDemandPolicy.demand(SwarmTaskType.RANGED_SUPPORT, signals));
        assertEquals(0.30, SwarmTaskDemandPolicy.demand(SwarmTaskType.RESERVE, signals));
    }
}
