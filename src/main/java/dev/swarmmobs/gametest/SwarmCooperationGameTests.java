package dev.swarmmobs.gametest;

import dev.swarmmobs.SwarmMobs;
import dev.swarmmobs.agent.SwarmAgentProfiles;
import dev.swarmmobs.agent.SwarmZombieVariant;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

public final class SwarmCooperationGameTests {
    private static final String TEMPLATE = "empty5x4x5";

    private SwarmCooperationGameTests() {}

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_focused_cooperation",
            templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE,
            timeoutTicks = 40)
    public static void zombieGetsStableBoundedFunctionalVariant(GameTestHelper helper) {
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        SwarmZombieVariant first = SwarmAgentProfiles.zombieVariant(zombie);
        SwarmZombieVariant second = SwarmAgentProfiles.zombieVariant(zombie);

        if (first == null || first != second) {
            helper.fail("Zombie functional variant was not stable");
            return;
        }
        if (first.communicationRadiusMultiplier() < 1.0
                || first.communicationRadiusMultiplier() > 1.60
                || first.searchRadiusMultiplier() < 0.88
                || first.searchRadiusMultiplier() > 1.28
                || first.cohesionMultiplier() < 1.0
                || first.cohesionMultiplier() > 1.35) {
            helper.fail("Zombie functional variant exceeded its bounded profile");
            return;
        }
        helper.succeed();
    }
}
