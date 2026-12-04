package dev.swarmmobs.agent;

import dev.swarmmobs.algorithm.SwarmTaskBidPolicy;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SwarmZombieVariantPolicyTest {
    @Test
    void uuidAssignmentIsStableAndNullFallsBackToGeneralist() {
        UUID id = UUID.fromString("c8b73e7a-3e7b-4d17-a8f2-1c4c1c3d7f91");
        assertEquals(SwarmZombieVariantPolicy.forEntity(id),
                SwarmZombieVariantPolicy.forEntity(id));
        assertEquals(SwarmZombieVariant.GENERALIST,
                SwarmZombieVariantPolicy.forEntity(null));
    }

    @Test
    void deterministicPopulationContainsEveryFunctionalVariant() {
        EnumSet<SwarmZombieVariant> found = EnumSet.noneOf(SwarmZombieVariant.class);
        for (long index = 0; index < 2000; index++) {
            found.add(SwarmZombieVariantPolicy.forEntity(new UUID(0x51A7L, index)));
        }
        assertEquals(EnumSet.allOf(SwarmZombieVariant.class), found);
    }

    @Test
    void variantProfilesRemainInsideRuntimeBudgets() {
        for (SwarmZombieVariant variant : SwarmZombieVariant.values()) {
            assertTrue(variant.communicationRadiusMultiplier() >= 1.0);
            assertTrue(variant.communicationRadiusMultiplier() <= 1.60);
            assertTrue(variant.targetRadiusMultiplier() >= 0.95);
            assertTrue(variant.targetRadiusMultiplier() <= 1.18);
            assertTrue(variant.searchRadiusMultiplier() >= 0.88);
            assertTrue(variant.searchRadiusMultiplier() <= 1.28);
            assertTrue(variant.cohesionMultiplier() >= 1.0);
            assertTrue(variant.cohesionMultiplier() <= 1.35);
            assertTrue(variant.congestionPenaltyMultiplier() >= 1.0);
            assertTrue(variant.congestionPenaltyMultiplier() <= 1.35);
        }
    }

    @Test
    void variantsOnlyChangeSearchTaskCapability() {
        double generalistSearch = SwarmTaskBidPolicy.capability(
                SwarmAgentArchetype.ASSAULT, SwarmTaskType.SEARCH, SwarmZombieVariant.GENERALIST);
        double scoutSearch = SwarmTaskBidPolicy.capability(
                SwarmAgentArchetype.ASSAULT, SwarmTaskType.SEARCH, SwarmZombieVariant.SCOUT);
        assertTrue(scoutSearch > generalistSearch);

        assertEquals(
                SwarmTaskBidPolicy.capability(SwarmAgentArchetype.ASSAULT, SwarmTaskType.RESERVE),
                SwarmTaskBidPolicy.capability(SwarmAgentArchetype.ASSAULT,
                        SwarmTaskType.RESERVE, SwarmZombieVariant.SCOUT),
                1e-9);
    }

    @Test
    void relayVariantExtendsInformationRangeWithoutChangingMovementProfile() {
        assertTrue(SwarmZombieVariant.RELAY.communicationRadiusMultiplier() > 1.0);
        assertEquals(1.0, SwarmZombieVariant.RELAY.cohesionMultiplier(), 1e-9);
        assertEquals(1.0, SwarmZombieVariant.RELAY.congestionPenaltyMultiplier(), 1e-9);
    }
}
