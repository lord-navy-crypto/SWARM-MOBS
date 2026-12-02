package dev.swarmmobs.gametest;

import dev.swarmmobs.SwarmMobs;
import dev.swarmmobs.config.SwarmConfig;
import dev.swarmmobs.herd.HerdSocialMemory;
import dev.swarmmobs.herd.HerdAlertMemory;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

public final class HerdRuntimeGameTests {
    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_herd_incident_memory", templateNamespace = SwarmMobs.MOD_ID,
            template = "empty5x4x5", timeoutTicks = 240)
    public static void sheepDamageEventMaturesAndExpires(GameTestHelper helper) {
        boolean enabled = SwarmConfig.ENABLED.get();
        boolean recovery = SwarmConfig.HERD_SOCIAL_RECOVERY_ENABLED.get();
        Runnable restore = () -> {
            SwarmConfig.ENABLED.set(enabled);
            SwarmConfig.HERD_SOCIAL_RECOVERY_ENABLED.set(recovery);
        };
        try {
            SwarmConfig.ENABLED.set(true);
            SwarmConfig.HERD_SOCIAL_RECOVERY_ENABLED.set(true);
            helper.setBlock(new BlockPos(2,0,2), Blocks.STONE);
            var sheep = helper.spawn(EntityType.SHEEP, new BlockPos(2,1,2));
            sheep.setNoAi(true);
            var level = helper.getLevel();
            long at = level.getGameTime();
            if (!sheep.hurt(level.damageSources().generic(), 1.0F)
                    || HerdSocialMemory.lastHurt(sheep, level) != at) {
                restore.run();
                helper.fail("Real damage event was not recorded");
                return;
            }
            helper.runAfterDelay(65, () -> {
                if (HerdSocialMemory.lastHurt(sheep, level) != at
                        || !HerdSocialMemory.hasRecoverable(level, EntityType.SHEEP)) {
                    restore.run();
                    helper.fail("Real sheep incident did not mature");
                }
            });
            helper.runAfterDelay(205, () -> {
                try {
                    if (HerdSocialMemory.lastHurt(sheep, level) != -1L) {
                        helper.fail("Expired incident was retained");
                        return;
                    }
                    helper.succeed();
                } finally {
                    restore.run();
                }
            });
        } catch (RuntimeException error) {
            restore.run();
            throw error;
        }
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_herd_alert_dispatch", templateNamespace = SwarmMobs.MOD_ID,
            template = "empty5x4x5", timeoutTicks = 100)
    public static void damageAlertsVisibleSameSpeciesPeersOnly(GameTestHelper helper) {
        boolean enabled = SwarmConfig.ENABLED.get();
        boolean alert = SwarmConfig.HERD_ALERT_ENABLED.get();
        try {
            SwarmConfig.ENABLED.set(true);
            SwarmConfig.HERD_ALERT_ENABLED.set(true);
            helper.setBlock(new BlockPos(1,0,1), Blocks.STONE);
            helper.setBlock(new BlockPos(4,0,1), Blocks.STONE);
            helper.setBlock(new BlockPos(2,0,4), Blocks.STONE);
            Animal source = helper.spawn(EntityType.SHEEP, new BlockPos(1,1,1));
            Animal peer = helper.spawn(EntityType.SHEEP, new BlockPos(4,1,1));
            Animal otherSpecies = helper.spawn(EntityType.COW, new BlockPos(2,1,4));
            source.setNoAi(true);
            peer.setNoAi(true);
            otherSpecies.setNoAi(true);

            if (!source.hurt(helper.getLevel().damageSources().generic(), 1.0F)) {
                helper.fail("Sheep did not accept the test damage");
                return;
            }
            if (!HerdAlertMemory.isAlerted(peer, helper.getLevel())) {
                helper.fail("Visible same-species peer did not receive the herd alert");
                return;
            }
            if (HerdAlertMemory.isAlerted(otherSpecies, helper.getLevel())) {
                helper.fail("Herd alert crossed species boundaries");
                return;
            }
            helper.succeed();
        } finally {
            SwarmConfig.ENABLED.set(enabled);
            SwarmConfig.HERD_ALERT_ENABLED.set(alert);
        }
    }

    private HerdRuntimeGameTests() {}
}
