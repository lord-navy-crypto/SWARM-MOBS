package dev.swarmmobs.gametest;

import dev.swarmmobs.SwarmMobs;
import dev.swarmmobs.ai.SwarmAiActiveState;
import dev.swarmmobs.ai.SwarmStrategyDecision;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Runtime validation against the actual Overworld, Nether, and End ServerLevel
 * instances created by the GameTest server.
 */
public final class SwarmAiDimensionGameTests {
    private static final String TEMPLATE = "empty5x4x5";

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_ai_dimension_isolation",
            templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE,
            timeoutTicks = 20)
    public static void activeStrategiesRemainIsolatedAcrossLoadedDimensions(
            GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        var server = overworld.getServer();
        ServerLevel nether = server.getLevel(Level.NETHER);
        ServerLevel end = server.getLevel(Level.END);
        if (nether == null || end == null) {
            helper.fail("GameTest server did not expose both Nether and End ServerLevels");
            return;
        }

        String overworldId = overworld.dimension().location().toString();
        String netherId = nether.dimension().location().toString();
        String endId = end.dimension().location().toString();

        SwarmAiActiveState.clear(overworldId);
        SwarmAiActiveState.clear(netherId);
        SwarmAiActiveState.clear(endId);
        try {
            SwarmAiActiveState.consider(overworldId,
                    decision(SwarmStrategyDecision.Mode.ENCIRCLE),
                    overworld.getGameTime(), 200, 0);
            SwarmAiActiveState.consider(netherId,
                    decision(SwarmStrategyDecision.Mode.CONCENTRATE),
                    nether.getGameTime(), 200, 0);
            SwarmAiActiveState.consider(endId,
                    decision(SwarmStrategyDecision.Mode.REGROUP),
                    end.getGameTime(), 200, 0);

            var overworldState = SwarmAiActiveState.snapshot(overworldId, overworld.getGameTime());
            var netherState = SwarmAiActiveState.snapshot(netherId, nether.getGameTime());
            var endState = SwarmAiActiveState.snapshot(endId, end.getGameTime());

            if (!overworldState.active()
                    || overworldState.decision().mode() != SwarmStrategyDecision.Mode.ENCIRCLE
                    || !netherState.active()
                    || netherState.decision().mode() != SwarmStrategyDecision.Mode.CONCENTRATE
                    || !endState.active()
                    || endState.decision().mode() != SwarmStrategyDecision.Mode.REGROUP) {
                helper.fail("Active strategy state leaked or failed to persist across dimensions");
                return;
            }

            SwarmAiActiveState.consider(overworldId,
                    SwarmStrategyDecision.baseline("test-ai", "Clear only the Overworld overlay."),
                    overworld.getGameTime(), 200, 0);

            if (SwarmAiActiveState.snapshot(overworldId, overworld.getGameTime()).active()
                    || !SwarmAiActiveState.snapshot(netherId, nether.getGameTime()).active()
                    || !SwarmAiActiveState.snapshot(endId, end.getGameTime()).active()) {
                helper.fail("Clearing one dimension modified another dimension's strategy");
                return;
            }

            helper.succeed();
        } finally {
            SwarmAiActiveState.clear(overworldId);
            SwarmAiActiveState.clear(netherId);
            SwarmAiActiveState.clear(endId);
        }
    }

    private static SwarmStrategyDecision decision(SwarmStrategyDecision.Mode mode) {
        return new SwarmStrategyDecision(
                mode, 1.1, 1.0, 1.0, 1.0,
                "cross-dimension GameTest", "test-ai"
        );
    }

    private SwarmAiDimensionGameTests() {}
}
