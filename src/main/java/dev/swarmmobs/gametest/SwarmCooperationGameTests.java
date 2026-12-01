package dev.swarmmobs.gametest;

import dev.swarmmobs.SwarmMobs;
import dev.swarmmobs.agent.SwarmAgentProfiles;
import dev.swarmmobs.agent.SwarmAgentState;
import dev.swarmmobs.agent.SwarmNavigationMode;
import dev.swarmmobs.agent.SwarmRole;
import dev.swarmmobs.agent.SwarmZombieVariant;
import dev.swarmmobs.config.SwarmConfig;
import dev.swarmmobs.data.SwarmAttachments;
import dev.swarmmobs.goal.SwarmApproachGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;


public final class SwarmCooperationGameTests {
    private static final String TEMPLATE = "empty5x4x5";

    private SwarmCooperationGameTests() {}

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_focused_navigation",
            templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE,
            timeoutTicks = 60)
    public static void zombieUsesVerifiedVerticalWaypointWhenLateralRoutesAreBlocked(
            GameTestHelper helper
    ) {
        boolean previousEnabled = SwarmConfig.ENABLED.get();
        boolean previousAvoidance = SwarmConfig.NAV_OBSTACLE_AVOIDANCE_ENABLED.get();
        boolean previousPathEvidence = SwarmConfig.NAV_PATH_EVIDENCE_ENABLED.get();
        boolean previousWalkability = SwarmConfig.NAV_WALKABILITY_ENABLED.get();
        double previousLookahead = SwarmConfig.NAV_OBSTACLE_LOOKAHEAD.get();
        double previousLateral = SwarmConfig.NAV_OBSTACLE_LATERAL_DISTANCE.get();
        int previousBudget = SwarmConfig.NAV_PATH_EVIDENCE_BUDGET_PER_TICK.get();
        int previousProbeInterval = SwarmConfig.NAV_OBSTACLE_PROBE_INTERVAL_TICKS.get();
        double previousMaxResidual = SwarmConfig.NAV_PATH_MAX_RESIDUAL_DISTANCE.get();

        SwarmConfig.ENABLED.set(true);
        SwarmConfig.NAV_OBSTACLE_AVOIDANCE_ENABLED.set(true);
        SwarmConfig.NAV_PATH_EVIDENCE_ENABLED.set(true);
        SwarmConfig.NAV_WALKABILITY_ENABLED.set(true);
        SwarmConfig.NAV_OBSTACLE_LOOKAHEAD.set(2.5);
        SwarmConfig.NAV_OBSTACLE_LATERAL_DISTANCE.set(0.5);
        SwarmConfig.NAV_PATH_EVIDENCE_BUDGET_PER_TICK.set(96);
        SwarmConfig.NAV_OBSTACLE_PROBE_INTERVAL_TICKS.set(1);
        // Require exact route evidence: the first candidate is geometrically
        // clear but unsupported; the second is grounded and actually reachable.
        SwarmConfig.NAV_PATH_MAX_RESIDUAL_DISTANCE.set(0.0);

        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 4; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        // An overhead wall blocks the forward and lateral probes. The first
        // vertical candidate has a tolerated one-block support drop, but no
        // exact path; a short staircase leads to the second, grounded point.
        for (int z = 0; z <= 4; z++) {
            helper.setBlock(new BlockPos(4, 4, z), Blocks.STONE);
        }
        helper.setBlock(new BlockPos(1, 2, 2), Blocks.STONE);
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.STONE);
        helper.setBlock(new BlockPos(3, 1, 2), Blocks.STONE);

        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 3, 2));
        // Let physics establish a real grounded start while suppressing unrelated AI goals.
        zombie.setNoAi(true);
        Vec3 target = helper.absoluteVec(new Vec3(6.5, 1.0, 2.5));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(target.x, target.y, target.z);

        helper.runAfterDelay(4, () -> {
            try {
                zombie.setNoAi(false);
                SwarmAgentState state = zombie.getData(SwarmAttachments.AGENT_STATE.get());
                state.rememberTarget(player.getUUID(), helper.getTick(), true);
                state.updateLocalPlan(
                        0, 0, SwarmRole.CHASER,
                        player.getX(), player.getZ(),
                        0.0, 0.0
                );
                zombie.setTarget(player);

                BlockPos frontProbe = BlockPos.containing(
                        zombie.getX() + SwarmConfig.NAV_OBSTACLE_LOOKAHEAD.get(),
                        zombie.getY(),
                        zombie.getZ()
                );
                if (!helper.getLevel().getBlockState(frontProbe.above()).is(Blocks.STONE)) {
                    helper.fail("Vertical-route fixture front probe is not blocked at head height: "
                            + frontProbe.above());
                    return;
                }
                double[] lateralScales = {0.75, -0.75, 1.50, -1.50};
                for (double scale : lateralScales) {
                    BlockPos lateralProbe = BlockPos.containing(
                            frontProbe.getX(),
                            zombie.getY() + 1.0,
                            zombie.getZ() + 0.5 * scale
                    );
                    if (!helper.getLevel().getBlockState(lateralProbe).is(Blocks.STONE)) {
                        helper.fail("A lateral route was not blocked as intended: " + lateralProbe);
                        return;
                    }
                }

                SwarmApproachGoal goal = zombie.goalSelector.getAvailableGoals().stream()
                        .map(wrapped -> wrapped.getGoal())
                        .filter(SwarmApproachGoal.class::isInstance)
                        .map(SwarmApproachGoal.class::cast)
                        .findFirst()
                        .orElse(null);
                if (goal == null || !goal.canUse()) {
                    helper.fail("Vertical-route fixture did not activate SwarmApproachGoal");
                    return;
                }
                zombie.goalSelector.removeGoal(goal);
                goal.start();

                if (state.navigationMode() != SwarmNavigationMode.OBSTACLE_DETOUR) {
                    BlockPos lowerCandidate = BlockPos.containing(
                            frontProbe.getX(), player.getY(), frontProbe.getZ());
                    var directPath = zombie.getNavigation().createPath(lowerCandidate, 0);
                    String pathEvidence = directPath == null
                            ? "null"
                            : "canReach=" + directPath.canReach()
                                    + " nodes=" + directPath.getNodeCount()
                                    + " residual=" + directPath.getDistToTarget();
                    helper.fail("Planner did not select a verified vertical detour; mode="
                            + state.navigationMode()
                            + " candidates=" + state.plannerCandidateCount()
                            + " unreachable=" + state.plannerUnreachableCount()
                            + " pathQueries=" + state.plannerPathQueryCount()
                            + " lowerCandidate=" + lowerCandidate
                            + " candidateState=" + helper.getLevel().getBlockState(lowerCandidate)
                            + " supportState=" + helper.getLevel().getBlockState(lowerCandidate.below())
                            + " directPath={" + pathEvidence + "}");
                    return;
                }
                if (Math.abs(state.navigationWaypointY() - player.getY()) > 0.01) {
                    helper.fail("Vertical waypoint Y was not carried into navigation telemetry: "
                            + state.navigationWaypointY() + " expected=" + player.getY());
                    return;
                }
                if (state.navigationCommandRejections() != 0L) {
                    helper.fail("Minecraft PathNavigation rejected the selected vertical waypoint");
                    return;
                }

                helper.succeed();
            } finally {
                SwarmConfig.ENABLED.set(previousEnabled);
                SwarmConfig.NAV_OBSTACLE_AVOIDANCE_ENABLED.set(previousAvoidance);
                SwarmConfig.NAV_PATH_EVIDENCE_ENABLED.set(previousPathEvidence);
                SwarmConfig.NAV_WALKABILITY_ENABLED.set(previousWalkability);
                SwarmConfig.NAV_OBSTACLE_LOOKAHEAD.set(previousLookahead);
                SwarmConfig.NAV_OBSTACLE_LATERAL_DISTANCE.set(previousLateral);
                SwarmConfig.NAV_PATH_EVIDENCE_BUDGET_PER_TICK.set(previousBudget);
                SwarmConfig.NAV_OBSTACLE_PROBE_INTERVAL_TICKS.set(previousProbeInterval);
                SwarmConfig.NAV_PATH_MAX_RESIDUAL_DISTANCE.set(previousMaxResidual);
            }
        });
    }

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
