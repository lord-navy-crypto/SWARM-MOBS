package dev.swarmmobs.gametest;
import dev.swarmmobs.SwarmMobs;
import dev.swarmmobs.agent.SwarmAgentProfiles;
import dev.swarmmobs.playerhunter.PlayerHunter;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Form;
import dev.swarmmobs.registry.SwarmEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Pose;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
public final class PlayerHunterGameTests {
    private static final String TEMPLATE = "empty5x4x5";
    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 30)
    public static void playerHunterRegistersAsEliteSwarmAgentAndMorphsSafely(GameTestHelper helper) {
        PlayerHunter hunter = helper.spawn(SwarmEntities.PLAYER_HUNTER.get(), new BlockPos(2, 1, 2));
        if (!SwarmAgentProfiles.isSupported(hunter)) {
            helper.fail("Player Hunter was not admitted to the heterogeneous Swarm AI"); return;
        }
        if (hunter.getMaxHealth() < 40.0F) {
            helper.fail("Player Hunter did not receive its elite health attributes"); return;
        }
        if (!hunter.trySetForm(Form.CRAWLING) || hunter.getBbHeight() > 0.7F) {
            helper.fail("Player Hunter could not safely enter its low-profile crawl form"); return;
        }
        if (!hunter.trySetForm(Form.STANDARD) || hunter.getBbHeight() < 1.8F) {
            helper.fail("Player Hunter could not safely restore its standard hitbox"); return;
        }
        if (hunter.getDefaultDimensions(Pose.STANDING).width() < 0.5F) {
            helper.fail("Player Hunter default dimensions are unexpectedly narrow"); return;
        }
        helper.succeed();
    }
    private PlayerHunterGameTests() {}
}
