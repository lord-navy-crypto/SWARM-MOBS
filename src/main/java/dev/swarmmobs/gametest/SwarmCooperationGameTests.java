package dev.swarmmobs.gametest;

import dev.swarmmobs.SwarmMobs;
import dev.swarmmobs.agent.SwarmAgentProfiles;
import dev.swarmmobs.algorithm.SwarmRouteFailureCause;
import dev.swarmmobs.algorithm.SwarmRouteFailureRegistry;
import dev.swarmmobs.agent.SwarmAgentArchetype;
import dev.swarmmobs.agent.SwarmAgentState;
import dev.swarmmobs.agent.SwarmNavigationMode;
import dev.swarmmobs.agent.SwarmRole;
import dev.swarmmobs.agent.SwarmSpecialization;
import dev.swarmmobs.agent.SwarmTaskType;
import dev.swarmmobs.agent.SwarmZombieVariant;
import dev.swarmmobs.config.SwarmConfig;
import dev.swarmmobs.data.SwarmAttachments;
import dev.swarmmobs.goal.SwarmApproachGoal;
import dev.swarmmobs.algorithm.SwarmCrowdWaypointWorldPolicy;
import dev.swarmmobs.algorithm.SwarmCombatPlanner.Vec2;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;


public final class SwarmCooperationGameTests {
    private static final String TEMPLATE = "empty5x4x5";

    private SwarmCooperationGameTests() {}

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_focused_cooperation",
            templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE,
            timeoutTicks = 40)
    public static void routeFailureMemorySeparatesSpeciesAndFailureSources(
            GameTestHelper helper) {
        PathfinderMob spider = helper.spawn(EntityType.SPIDER, new BlockPos(1, 1, 1));
        PathfinderMob zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 1));
        PathfinderMob skeleton = helper.spawn(EntityType.SKELETON, new BlockPos(3, 1, 1));
        PathfinderMob creeper = helper.spawn(EntityType.CREEPER, new BlockPos(4, 1, 1));
        var level = helper.getLevel();
        var spiderType = SwarmAgentProfiles.profile(spider).archetype();
        var zombieType = SwarmAgentProfiles.profile(zombie).archetype();
        var skeletonType = SwarmAgentProfiles.profile(skeleton).archetype();
        var creeperType = SwarmAgentProfiles.profile(creeper).archetype();
        BlockPos failedCell = new BlockPos(2, 1, 2);
        long now = level.getGameTime();

        try {
            SwarmRouteFailureRegistry.reportFailure(level, spiderType,
                    SwarmRouteFailureCause.PATH_EVIDENCE_REJECTED, failedCell, now);
            SwarmRouteFailureRegistry.reportFailure(level, spiderType,
                    SwarmRouteFailureCause.NAVIGATION_COMMAND_REJECTED, failedCell, now + 1);
            if (SwarmRouteFailureRegistry.shouldAvoid(level, spiderType,
                    failedCell, now + 2, 2, 140)) {
                helper.fail("Different failure sources were incorrectly combined into one streak");
                return;
            }
            if (SwarmRouteFailureRegistry.shouldAvoid(level, zombieType,
                    failedCell, now + 2, 2, 140)
                    || SwarmRouteFailureRegistry.shouldAvoid(level, skeletonType,
                            failedCell, now + 2, 2, 160)
                    || SwarmRouteFailureRegistry.shouldAvoid(level, creeperType,
                            failedCell, now + 2, 3, 200)) {
                helper.fail("A Spider route failure leaked into another species");
                return;
            }

            SwarmRouteFailureRegistry.reportFailure(level, spiderType,
                    SwarmRouteFailureCause.PATH_EVIDENCE_REJECTED, failedCell, now + 2);
            if (!SwarmRouteFailureRegistry.shouldAvoid(level, spiderType,
                    failedCell, now + 3, 2, 140)) {
                helper.fail("Repeated same-source Spider failures were not shared");
                return;
            }

            SwarmRouteFailureRegistry.reportFailure(level, zombieType,
                    SwarmRouteFailureCause.PATH_EVIDENCE_REJECTED, failedCell, now + 1);
            SwarmRouteFailureRegistry.reportFailure(level, zombieType,
                    SwarmRouteFailureCause.PATH_EVIDENCE_REJECTED, failedCell, now + 2);
            if (!SwarmRouteFailureRegistry.shouldAvoid(level, zombieType,
                    failedCell, now + 3, 2, 140)) {
                helper.fail("Same-species Zombie route evidence was not shared");
                return;
            }

            SwarmRouteFailureRegistry.reportSuccess(level, spiderType, failedCell);
            if (SwarmRouteFailureRegistry.shouldAvoid(level, spiderType,
                    failedCell, now + 3, 2, 140)
                    || !SwarmRouteFailureRegistry.shouldAvoid(level, zombieType,
                            failedCell, now + 3, 2, 140)) {
                helper.fail("A successful Spider route cleared or retained the wrong species memory");
                return;
            }
            helper.succeed();
        } finally {
            SwarmRouteFailureRegistry.reportSuccess(level, spiderType, failedCell);
            SwarmRouteFailureRegistry.reportSuccess(level, zombieType, failedCell);
            SwarmRouteFailureRegistry.reportSuccess(level, skeletonType, failedCell);
            SwarmRouteFailureRegistry.reportSuccess(level, creeperType, failedCell);
        }
    }


    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_focused_navigation",
            templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE,
            timeoutTicks = 40)
    public static void tacticalSideStepRequiresContinuousTerrain(GameTestHelper helper) {
        for (int x = 1; x <= 4; x++) {
            helper.setBlock(new BlockPos(x, 0, 2), Blocks.STONE);
            helper.setBlock(new BlockPos(x, 1, 2), Blocks.AIR);
            helper.setBlock(new BlockPos(x, 2, 2), Blocks.AIR);
        }

        Vec3 startWorld = helper.absoluteVec(new Vec3(1.5, 1.0, 2.5));
        Vec3 endWorld = helper.absoluteVec(new Vec3(4.0, 1.0, 2.5));
        Vec2 start = new Vec2(startWorld.x, startWorld.z);
        Vec2 end = new Vec2(endWorld.x, endWorld.z);

        if (!SwarmCrowdWaypointWorldPolicy.locallyTraversableCorridor(
                helper.getLevel(), startWorld.y, start, end)) {
            helper.fail("Clear, supported lateral corridor was rejected");
            return;
        }

        // A passable endpoint is not enough: an intermediate wall must
        // invalidate the short tactical side-step.
        helper.setBlock(new BlockPos(3, 1, 2), Blocks.STONE);
        if (SwarmCrowdWaypointWorldPolicy.locallyTraversableCorridor(
                helper.getLevel(), startWorld.y, start, end)) {
            helper.fail("Corridor crossed an intermediate solid block");
            return;
        }

        helper.setBlock(new BlockPos(3, 1, 2), Blocks.AIR);
        helper.setBlock(new BlockPos(4, 0, 2), Blocks.AIR);
        if (SwarmCrowdWaypointWorldPolicy.locallyTraversableCorridor(
                helper.getLevel(), startWorld.y, start, end)) {
            helper.fail("Corridor accepted a candidate with missing floor support");
            return;
        }

        helper.succeed();
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_focused_navigation",
            templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE,
            timeoutTicks = 60)
    public static void zombieRejectsUnreachableVerticalWaypointsWhenLateralRoutesAreBlocked(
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

                if (state.navigationMode() != SwarmNavigationMode.PLAN) {
                    helper.fail("Planner accepted an unverified vertical waypoint: mode="
                            + state.navigationMode());
                    return;
                }
                if (state.plannerCandidateCount() != 6
                        || state.plannerUnreachableCount() != 2
                        || state.plannerPathQueryCount() != 2) {
                    helper.fail("Planner did not evaluate and reject both bounded vertical candidates"
                            + " candidates=" + state.plannerCandidateCount()
                            + " unreachable=" + state.plannerUnreachableCount()
                            + " pathQueries=" + state.plannerPathQueryCount());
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


    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_focused_tactical_squad",
            templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE,
            timeoutTicks = 90)
    public static void twentyMixedMobsBuildOneSurroundPlanWithinNeighborBudget(
            GameTestHelper helper) {
        SwarmRuntimeGameTests.TestPlayerHandle handle =
                SwarmRuntimeGameTests.createTickingTestPlayer(helper, GameType.SURVIVAL);
        var player = handle.player();
        boolean previousEnabled = SwarmConfig.ENABLED.get();
        boolean previousDivision = SwarmConfig.DIVISION_OF_LABOR_ENABLED.get();
        int previousPatternHold = SwarmConfig.TACTICAL_PATTERN_HYSTERESIS_TICKS.get();
        Runnable restore = () -> {
            SwarmConfig.ENABLED.set(previousEnabled);
            SwarmConfig.DIVISION_OF_LABOR_ENABLED.set(previousDivision);
            SwarmConfig.TACTICAL_PATTERN_HYSTERESIS_TICKS.set(previousPatternHold);
            handle.close();
        };

        try {
            SwarmConfig.ENABLED.set(true);
            SwarmConfig.DIVISION_OF_LABOR_ENABLED.set(true);
            SwarmConfig.TACTICAL_PATTERN_HYSTERESIS_TICKS.set(0);

            // Keep every entity and support block inside the declared 5x4x5
            // GameTest template. Two vertical layers provide twenty distinct
            // spawn positions without relying on neighboring chunks.
            for (int x = 0; x <= 4; x++) {
                for (int z = 0; z <= 4; z++) {
                    helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                }
            }

            Vec3 target = helper.absoluteVec(new Vec3(2.5, 1.5, 0.5));
            player.setPos(target.x, target.y, target.z);
            player.setNoGravity(true);
            player.setInvulnerable(true);

            // A 5x2 footprint on two vertical levels starts on one side of
            // the target. Every spawn remains inside the 5x4x5 test template.
            List<BlockPos> positions = new ArrayList<>(20);
            // Put the five Creepers on the farther row so this geometry test
            // never triggers their native close-range fuse behavior.
            for (int y : new int[]{1, 3}) {
                for (int x = 0; x <= 4; x++) {
                    positions.add(new BlockPos(x, y, 4));
                }
            }
            for (int y : new int[]{1, 3}) {
                for (int x = 0; x <= 4; x++) {
                    positions.add(new BlockPos(x, y, 3));
                }
            }
            List<PathfinderMob> mobs = new ArrayList<>(positions.size());
            for (int i = 0; i < positions.size(); i++) {
                BlockPos spawn = positions.get(i);
                PathfinderMob mob;
                if (i < 5) {
                    mob = helper.spawn(EntityType.CREEPER, spawn);
                } else if (i < 10) {
                    mob = helper.spawn(EntityType.SKELETON, spawn);
                } else if (i < 15) {
                    mob = helper.spawn(EntityType.SPIDER, spawn);
                } else {
                    mob = helper.spawn(EntityType.ZOMBIE, spawn);
                }
                mob.setNoGravity(true);
                mob.setInvulnerable(true);
                var movementSpeed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
                if (movementSpeed != null) {
                    movementSpeed.setBaseValue(0.0);
                }
                mob.setTarget(player);
                mobs.add(mob);
            }

            helper.runAfterDelay(42, () -> {
                try {
                    EnumSet<SwarmRole> roles = EnumSet.noneOf(SwarmRole.class);
                    Set<Long> distinctDestinations = new HashSet<>();
                    int targeted = 0;
                    int inCombat = 0;
                    int planned = 0;
                    int surroundPlans = 0;
                    int combinedArmsPlans = 0;
                    int laneUsers = 0;

                    for (PathfinderMob mob : mobs) {
                        if (!mob.isAlive()) {
                            helper.fail("A member of the 20-mob tactical squad did not survive the fixture");
                            return;
                        }
                        SwarmAgentState state = mob.getData(SwarmAttachments.AGENT_STATE.get());
                        if (state == null) {
                            helper.fail("A mixed-species mob did not expose SwarmAgentState");
                            return;
                        }
                        if (player.getUUID().equals(state.targetId())) targeted++;
                        if (state.engagementMode()
                                == dev.swarmmobs.algorithm.SwarmEngagementPolicy.Mode.COMBAT) {
                            inCombat++;
                        }
                        if (state.hasDestination()) {
                            planned++;
                            long x = Math.round(state.destinationX() * 4.0);
                            long z = Math.round(state.destinationZ() * 4.0);
                            distinctDestinations.add((x << 32) ^ (z & 0xffffffffL));
                        }
                        if (state.neighborCount() > SwarmConfig.MAX_NEIGHBORS.get()) {
                            helper.fail("Local neighbor count exceeded the configured cap: "
                                    + state.neighborCount());
                            return;
                        }
                        if (state.tacticalPattern().startsWith("SURROUND_")) surroundPlans++;
                        if (state.tacticalPattern().contains("FULL_COMBINED_ARMS")) {
                            combinedArmsPlans++;
                        }
                        if (state.crowdLaneUses() > 0) laneUsers++;
                        roles.add(state.role());
                    }

                    if (targeted < 18 || inCombat < 18 || planned < 18) {
                        helper.fail("The mixed squad did not converge on one live combat target: "
                                + "targeted=" + targeted + ", combat=" + inCombat
                                + ", planned=" + planned);
                        return;
                    }
                    if (surroundPlans < 16) {
                        helper.fail("The asymmetric 20-mob squad did not establish enough SURROUND plans: "
                                + surroundPlans);
                        return;
                    }
                    if (combinedArmsPlans < 12) {
                        helper.fail("The local snapshots did not produce enough combined-arms plans: "
                                + combinedArmsPlans);
                        return;
                    }
                    if (distinctDestinations.size() < 5) {
                        helper.fail("The 20-mob squad did not demonstrate formation route diversity: "
                                + "distinctDestinations=" + distinctDestinations.size()
                                + ", crowdLaneUsers=" + laneUsers);
                        return;
                    }
                    if (!roles.containsAll(EnumSet.of(
                            SwarmRole.CHASER,
                            SwarmRole.FLANK_LEFT,
                            SwarmRole.FLANK_RIGHT,
                            SwarmRole.REAR_PRESSURE,
                            SwarmRole.RANGED_SUPPORT))) {
                        helper.fail("The mixed squad did not cover front, both flanks, rear, and ranged roles: "
                                + roles);
                        return;
                    }
                    helper.succeed();
                } finally {
                    restore.run();
                }
            });
        } catch (RuntimeException | Error exception) {
            restore.run();
            throw exception;
        }
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_focused_crowd_lane",
            templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE,
            timeoutTicks = 80)
    public static void denseAssaultSquadUsesAValidatedSideLane(GameTestHelper helper) {
        SwarmRuntimeGameTests.TestPlayerHandle handle =
                SwarmRuntimeGameTests.createTickingTestPlayer(helper, GameType.SURVIVAL);
        var player = handle.player();
        boolean previousEnabled = SwarmConfig.ENABLED.get();
        boolean previousDivision = SwarmConfig.DIVISION_OF_LABOR_ENABLED.get();
        int previousPlanInterval = SwarmConfig.PLAN_INTERVAL_TICKS.get();
        int previousPatternHold = SwarmConfig.TACTICAL_PATTERN_HYSTERESIS_TICKS.get();
        Runnable restore = () -> {
            SwarmConfig.ENABLED.set(previousEnabled);
            SwarmConfig.DIVISION_OF_LABOR_ENABLED.set(previousDivision);
            SwarmConfig.PLAN_INTERVAL_TICKS.set(previousPlanInterval);
            SwarmConfig.TACTICAL_PATTERN_HYSTERESIS_TICKS.set(previousPatternHold);
            handle.close();
        };

        try {
            SwarmConfig.ENABLED.set(true);
            SwarmConfig.DIVISION_OF_LABOR_ENABLED.set(true);
            SwarmConfig.PLAN_INTERVAL_TICKS.set(1);
            SwarmConfig.TACTICAL_PATTERN_HYSTERESIS_TICKS.set(0);

            // Give short side-lane probes a broad, flat support apron.
            // Candidate offsets must not fall outside the tiny spawn footprint.
            for (int x = -8; x <= 12; x++) {
                for (int z = -8; z <= 12; z++) {
                    helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                }
            }

            Vec3 target = helper.absoluteVec(new Vec3(2.5, 1.5, 0.5));
            player.setPos(target.x, target.y, target.z);
            player.setNoGravity(true);
            player.setInvulnerable(true);

            double[][] positions = {
                    {0.5, 3.5}, {2.0, 3.5}, {3.5, 3.5},
                    {0.5, 4.5}, {2.0, 4.5}, {3.5, 4.5}
            };
            List<PathfinderMob> mobs = new ArrayList<>(positions.length);
            for (double[] position : positions) {
                BlockPos spawn = new BlockPos((int) Math.floor(position[0]), 1,
                        (int) Math.floor(position[1]));
                PathfinderMob mob = helper.spawn(EntityType.ZOMBIE, spawn);
                Vec3 worldPosition = helper.absoluteVec(
                        new Vec3(position[0], 1.0, position[1]));
                mob.setPos(worldPosition.x, worldPosition.y, worldPosition.z);
                mob.setNoGravity(true);
                mob.setInvulnerable(true);
                var movementSpeed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
                if (movementSpeed != null) movementSpeed.setBaseValue(0.0);
                mob.setTarget(player);
                mobs.add(mob);
            }

            helper.runAfterDelay(20, () -> {
                int targeted = 0;
                int chasers = 0;
                int laneUsers = 0;
                StringBuilder details = new StringBuilder();
                for (PathfinderMob mob : mobs) {
                    SwarmAgentState state = mob.getData(SwarmAttachments.AGENT_STATE.get());
                    if (state == null) {
                        restore.run();
                        helper.fail("Crowd-lane fixture lost a SwarmAgentState");
                        return;
                    }
                    if (player.getUUID().equals(state.targetId())) targeted++;
                    if (state.role() == SwarmRole.CHASER) chasers++;
                    if (state.crowdLaneUses() > 0) laneUsers++;
                    details.append(state.role())
                            .append(":uses=").append(state.crowdLaneUses())
                            .append(",rejected=").append(state.crowdLaneRejected())
                            .append(",laneSide=").append(state.crowdLaneSide())
                            .append(",planner=").append(state.plannerContext())
                            .append(",unreachable=").append(state.plannerUnreachableCount())
                            .append(",destination=").append(state.hasDestination()
                                    ? String.format(java.util.Locale.ROOT, "%.2f,%.2f",
                                            state.destinationX(), state.destinationZ())
                                    : "none")
                            .append("; ");
                }

                if (targeted < 5 || chasers < 1 || laneUsers < 1) {
                    restore.run();
                    helper.fail("Dense same-target Assault squad did not apply a verified side lane: "
                            + "targeted=" + targeted + ", chasers=" + chasers
                            + ", laneUsers=" + laneUsers + ", members=[" + details + "]");
                    return;
                }
                restore.run();
                helper.succeed();
            });
        } catch (RuntimeException | Error exception) {
            restore.run();
            throw exception;
        }
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_focused_adaptive_patterns",
            templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE,
            timeoutTicks = 100)

    public static void liveTargetMotionChangesSquadGeometryAndReturnsToSurround(
            GameTestHelper helper) {
        SwarmRuntimeGameTests.TestPlayerHandle handle =
                SwarmRuntimeGameTests.createTickingTestPlayer(helper, GameType.SURVIVAL);
        var player = handle.player();
        boolean previousEnabled = SwarmConfig.ENABLED.get();
        boolean previousDivision = SwarmConfig.DIVISION_OF_LABOR_ENABLED.get();
        int previousPatternHold = SwarmConfig.TACTICAL_PATTERN_HYSTERESIS_TICKS.get();
        int previousPlanInterval = SwarmConfig.PLAN_INTERVAL_TICKS.get();
        Runnable restore = () -> {
            SwarmConfig.ENABLED.set(previousEnabled);
            SwarmConfig.DIVISION_OF_LABOR_ENABLED.set(previousDivision);
            SwarmConfig.TACTICAL_PATTERN_HYSTERESIS_TICKS.set(previousPatternHold);
            SwarmConfig.PLAN_INTERVAL_TICKS.set(previousPlanInterval);
            handle.close();
        };

        try {
            SwarmConfig.ENABLED.set(true);
            SwarmConfig.DIVISION_OF_LABOR_ENABLED.set(true);
            SwarmConfig.TACTICAL_PATTERN_HYSTERESIS_TICKS.set(0);
            // One-tick planning isolates the motion transitions while keeping
            // the live player inside the declared 5x4x5 test footprint.
            SwarmConfig.PLAN_INTERVAL_TICKS.set(1);

            for (int x = 0; x <= 4; x++) {
                for (int z = 0; z <= 4; z++) {
                    helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                }
            }

            Vec3 target = helper.absoluteVec(new Vec3(0.5, 1.5, 0.5));
            player.setPos(target.x, target.y, target.z);
            player.setNoGravity(true);
            player.setInvulnerable(true);

            int[][] positions = {
                    {0, 4}, {1, 4}, {3, 4}, {4, 4}
            };
            List<PathfinderMob> mobs = new ArrayList<>(positions.length);
            for (int i = 0; i < positions.length; i++) {
                BlockPos spawn = new BlockPos(positions[i][0], 1, positions[i][1]);
                PathfinderMob mob = switch (i) {
                    case 0 -> helper.spawn(EntityType.ZOMBIE, spawn);
                    case 1 -> helper.spawn(EntityType.SPIDER, spawn);
                    case 2 -> helper.spawn(EntityType.SKELETON, spawn);
                    default -> helper.spawn(EntityType.CREEPER, spawn);
                };
                mob.setNoGravity(true);
                mob.setInvulnerable(true);
                var movementSpeed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
                if (movementSpeed != null) movementSpeed.setBaseValue(0.0);
                mob.setTarget(player);
                mobs.add(mob);
            }

            helper.runAfterDelay(18, () -> {
                if (countPattern(mobs, "SURROUND") < 3) {
                    restore.run();
                    helper.fail("Stationary live target did not produce a stable SURROUND geometry");
                    return;
                }

                holdVelocity(helper, player, new Vec3(0.25, 0.0, 0.0), 4, () ->
                        helper.runAfterDelay(1, () -> {
                            if (countPattern(mobs, "SWEEP") < 3) {
                                restore.run();
                                helper.fail("Moderately moving live target did not switch the squad to SWEEP");
                                return;
                            }

                            // Reset position between motion profiles so the
                            // fast phase remains inside the 5x5 test footprint.
                            player.setPos(target.x, target.y, target.z);
                            player.setDeltaMovement(Vec3.ZERO);
                            holdVelocity(helper, player, new Vec3(0.65, 0.0, 0.0), 4, () ->
                                    helper.runAfterDelay(1, () -> {
                                        if (countPattern(mobs, "INTERCEPT") < 3) {
                                            restore.run();
                                            helper.fail("Fast moving live target did not switch the squad to INTERCEPT");
                                            return;
                                        }

                                        holdVelocity(helper, player, Vec3.ZERO, 4, () ->
                                                helper.runAfterDelay(1, () -> {
                                                    try {
                                                        if (countPattern(mobs, "SURROUND") < 3) {
                                                            helper.fail("Stopped live target did not return the squad to SURROUND");
                                                            return;
                                                        }
                                                        helper.succeed();
                                                    } finally {
                                                        restore.run();
                                                    }
                                                }));
                                    }));
                        }));
            });
        } catch (RuntimeException | Error exception) {
            restore.run();
            throw exception;
        }
    }

    private static int countPattern(List<PathfinderMob> mobs, String prefix) {
        int count = 0;
        for (PathfinderMob mob : mobs) {
            SwarmAgentState state = mob.getData(SwarmAttachments.AGENT_STATE.get());
            if (state != null && state.tacticalPattern().startsWith(prefix + "_")) {
                count++;
            }
        }
        return count;
    }

    private static void holdVelocity(GameTestHelper helper,
            net.minecraft.server.level.ServerPlayer player,
            Vec3 velocity, int remainingTicks, Runnable after) {
        if (remainingTicks <= 0) {
            after.run();
            return;
        }
        helper.runAfterDelay(1, () -> {
            player.setDeltaMovement(velocity);
            holdVelocity(helper, player, velocity, remainingTicks - 1, after);
        });
    }




    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_focused_zombie_stall_recovery",
            templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE,
            timeoutTicks = 50)
    public static void nativeNavigationStallTriggersZombieFlankRecovery(
            GameTestHelper helper) {
        SwarmRuntimeGameTests.TestPlayerHandle handle =
                SwarmRuntimeGameTests.createTickingTestPlayer(helper, GameType.SURVIVAL);
        var player = handle.player();
        boolean previousEnabled = SwarmConfig.ENABLED.get();
        boolean previousDivision = SwarmConfig.DIVISION_OF_LABOR_ENABLED.get();
        int previousPlanInterval = SwarmConfig.PLAN_INTERVAL_TICKS.get();
        int previousRoleHold = SwarmConfig.ROLE_HYSTERESIS_TICKS.get();
        int previousSpecializationHold = SwarmConfig.SPECIALIZATION_MIN_HOLD_TICKS.get();
        int previousCandidateHold = SwarmConfig.SPECIALIZATION_CANDIDATE_HYSTERESIS_TICKS.get();
        int previousStuckWindow = SwarmConfig.NAV_STUCK_WINDOW_TICKS.get();
        int previousRecoveryDuration = SwarmConfig.NAV_RECOVERY_DURATION_TICKS.get();
        boolean previousAvoidance = SwarmConfig.NAV_OBSTACLE_AVOIDANCE_ENABLED.get();
        Runnable restore = () -> {
            SwarmConfig.ENABLED.set(previousEnabled);
            SwarmConfig.DIVISION_OF_LABOR_ENABLED.set(previousDivision);
            SwarmConfig.PLAN_INTERVAL_TICKS.set(previousPlanInterval);
            SwarmConfig.ROLE_HYSTERESIS_TICKS.set(previousRoleHold);
            SwarmConfig.SPECIALIZATION_MIN_HOLD_TICKS.set(previousSpecializationHold);
            SwarmConfig.SPECIALIZATION_CANDIDATE_HYSTERESIS_TICKS.set(previousCandidateHold);
            SwarmConfig.NAV_STUCK_WINDOW_TICKS.set(previousStuckWindow);
            SwarmConfig.NAV_RECOVERY_DURATION_TICKS.set(previousRecoveryDuration);
            SwarmConfig.NAV_OBSTACLE_AVOIDANCE_ENABLED.set(previousAvoidance);
            handle.close();
        };

        try {
            SwarmConfig.ENABLED.set(true);
            SwarmConfig.DIVISION_OF_LABOR_ENABLED.set(true);
            SwarmConfig.PLAN_INTERVAL_TICKS.set(1);
            SwarmConfig.ROLE_HYSTERESIS_TICKS.set(0);
            SwarmConfig.SPECIALIZATION_MIN_HOLD_TICKS.set(200);
            SwarmConfig.SPECIALIZATION_CANDIDATE_HYSTERESIS_TICKS.set(200);
            SwarmConfig.NAV_STUCK_WINDOW_TICKS.set(12);
            SwarmConfig.NAV_RECOVERY_DURATION_TICKS.set(6);
            SwarmConfig.NAV_OBSTACLE_AVOIDANCE_ENABLED.set(false);

            // A one-block cage allows the native navigator to accept a
            // partial path toward the player, but the mob cannot make the
            // configured minimum progress or side-step out of the enclosure.
            for (int x = 1; x <= 3; x++) {
                for (int z = 1; z <= 3; z++) {
                    helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                }
            }
            for (int y = 1; y <= 3; y++) {
                for (int edge = 1; edge <= 3; edge++) {
                    helper.setBlock(new BlockPos(edge, y, 1), Blocks.STONE);
                    helper.setBlock(new BlockPos(edge, y, 3), Blocks.STONE);
                    helper.setBlock(new BlockPos(1, y, edge), Blocks.STONE);
                    helper.setBlock(new BlockPos(3, y, edge), Blocks.STONE);
                }
            }

            Vec3 target = helper.absoluteVec(new Vec3(14.5, 1.5, 2.5));
            player.setPos(target.x, target.y, target.z);
            player.setNoGravity(true);
            player.setInvulnerable(true);

            Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
            zombie.setInvulnerable(true);
            zombie.setTarget(player);
            SwarmAgentState state = zombie.getData(SwarmAttachments.AGENT_STATE.get());
            state.bindTacticalTarget(player.getUUID());
            state.rememberTarget(player.getUUID(), helper.getTick(), true);
            long now = helper.getLevel().getGameTime();
            state.stabilizeSpecialization(SwarmTaskType.FLANK,
                    SwarmSpecialization.FLANKER_LEFT, now, 0, 0);
            state.stabilizeRole(SwarmRole.FLANK_LEFT, now, 0);
            state.updateLocalPlan(0, 0, SwarmRole.FLANK_LEFT,
                    player.getX(), player.getZ(), 0.0, 0.0);

            SwarmApproachGoal goal = zombie.goalSelector.getAvailableGoals().stream()
                    .map(wrapped -> wrapped.getGoal())
                    .filter(SwarmApproachGoal.class::isInstance)
                    .map(SwarmApproachGoal.class::cast)
                    .findFirst()
                    .orElse(null);
            if (goal == null || !goal.canUse()) {
                helper.fail("Sealed-cage fixture did not activate SwarmApproachGoal");
                restore.run();
                return;
            }
            // Keep the real SwarmApproachGoal active but remove competing
            // vanilla movement goals. The entity and PathNavigation still tick.
            zombie.goalSelector.getAvailableGoals().stream()
                    .map(wrapped -> wrapped.getGoal())
                    .filter(other -> other != goal)
                    .toList()
                    .forEach(zombie.goalSelector::removeGoal);

            long startTick = helper.getLevel().getGameTime();
            boolean[] observedLeftFailure = {false};
            boolean[] observedRouteMemory = {false};
            boolean[] observedRightRecovery = {false};
            Runnable[] monitor = new Runnable[1];
            monitor[0] = () -> {
                try {
                    long tick = helper.getLevel().getGameTime();
                    observedLeftFailure[0] |= state.hasRecentNavigationPathFailure(
                            SwarmRole.FLANK_LEFT, tick, 80L);
                    observedRouteMemory[0] |= SwarmRouteFailureRegistry.size(
                            helper.getLevel(), SwarmAgentArchetype.ASSAULT, tick) > 0;
                    observedRightRecovery[0] |= state.role() == SwarmRole.FLANK_RIGHT
                            && state.activeAssaultRecoveryRole(tick) == SwarmRole.FLANK_RIGHT;

                    if (tick - startTick >= 70L) {
                        if (!observedLeftFailure[0]) {
                            helper.fail("No real left-flank stall was recorded; rejections="
                                    + state.navigationCommandRejections()
                                    + ", role=" + state.role()
                                    + ", task=" + state.currentTask());
                        } else if (!observedRouteMemory[0]) {
                            helper.fail("Native navigation stall was not stored in species route memory");
                        } else if (!observedRightRecovery[0]) {
                            helper.fail("Repeated native navigation stalls never reassigned the Zombie to the right flank; "
                                    + "finalRole=" + state.role()
                                    + ", rejections=" + state.navigationCommandRejections());
                        } else {
                            helper.succeed();
                        }
                        restore.run();
                        return;
                    }
                    helper.runAfterDelay(1, monitor[0]);
                } catch (RuntimeException | Error exception) {
                    restore.run();
                    throw exception;
                }
            };
            helper.runAfterDelay(1, monitor[0]);
                } finally {
                    if (tickReached(startTick, helper.getLevel().getGameTime(), 70L)) {
                        restore.run();
                    }
                }
            };
            helper.runAfterDelay(1, monitor[0]);
        } catch (RuntimeException | Error exception) {
            restore.run();
            throw exception;
        }
    }


    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_focused_zombie_flank_recovery",
            templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE,
            timeoutTicks = 50)
    public static void failedZombieFlankReassignsToUncoveredSide(GameTestHelper helper) {
        SwarmRuntimeGameTests.TestPlayerHandle handle =
                SwarmRuntimeGameTests.createTickingTestPlayer(helper, GameType.SURVIVAL);
        var player = handle.player();
        boolean previousEnabled = SwarmConfig.ENABLED.get();
        boolean previousDivision = SwarmConfig.DIVISION_OF_LABOR_ENABLED.get();
        int previousPlanInterval = SwarmConfig.PLAN_INTERVAL_TICKS.get();
        int previousRoleHold = SwarmConfig.ROLE_HYSTERESIS_TICKS.get();
        int previousSpecializationHold = SwarmConfig.SPECIALIZATION_MIN_HOLD_TICKS.get();
        Runnable restore = () -> {
            SwarmConfig.ENABLED.set(previousEnabled);
            SwarmConfig.DIVISION_OF_LABOR_ENABLED.set(previousDivision);
            SwarmConfig.PLAN_INTERVAL_TICKS.set(previousPlanInterval);
            SwarmConfig.ROLE_HYSTERESIS_TICKS.set(previousRoleHold);
            SwarmConfig.SPECIALIZATION_MIN_HOLD_TICKS.set(previousSpecializationHold);
            handle.close();
        };

        try {
            SwarmConfig.ENABLED.set(true);
            SwarmConfig.DIVISION_OF_LABOR_ENABLED.set(true);
            SwarmConfig.PLAN_INTERVAL_TICKS.set(1);
            SwarmConfig.ROLE_HYSTERESIS_TICKS.set(0);
            SwarmConfig.SPECIALIZATION_MIN_HOLD_TICKS.set(200);

            for (int x = 0; x <= 4; x++) {
                for (int z = 0; z <= 4; z++) {
                    helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                }
            }

            Vec3 target = helper.absoluteVec(new Vec3(2.5, 1.5, 0.5));
            player.setPos(target.x, target.y, target.z);
            player.setNoGravity(true);
            player.setInvulnerable(true);

            Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 3));
            zombie.setNoGravity(true);
            zombie.setInvulnerable(true);
            zombie.setTarget(player);

            SwarmAgentState state = zombie.getData(SwarmAttachments.AGENT_STATE.get());
            state.bindTacticalTarget(player.getUUID());
            long now = helper.getLevel().getGameTime();
            // Initialize the task episode before injecting the two rejection
            // samples; first-time specialization initialization clears stale
            // navigation evidence by design.
            state.stabilizeSpecialization(SwarmTaskType.RESERVE,
                    SwarmSpecialization.RESERVE, now, 0);
            state.stabilizeRole(SwarmRole.FLANK_LEFT, now, 0);
            long secondFailureTick = Math.max(1L, now);
            state.recordNavigationPathFailure(secondFailureTick - 1,
                    SwarmRole.FLANK_LEFT);
            state.recordNavigationPathFailure(secondFailureTick,
                    SwarmRole.FLANK_LEFT);

            helper.runAfterDelay(6, () -> {
                try {
                    if (state.role() != SwarmRole.FLANK_RIGHT) {
                        helper.fail("Failed Zombie flank was not reassigned to the open right side: "
                                + state.role() + ", target=" + state.targetId()
                                + ", direct=" + state.directObservation()
                                + ", task=" + state.currentTask()
                                + ", recentLeftFailure="
                                + state.hasRecentNavigationPathFailure(SwarmRole.FLANK_LEFT,
                                        helper.getLevel().getGameTime(), 80L));
                        return;
                    }
                    if (state.activeAssaultRecoveryRole(helper.getLevel().getGameTime())
                            != SwarmRole.FLANK_RIGHT) {
                        helper.fail("Zombie recovery role lease was not retained after reassignment");
                        return;
                    }
                    helper.succeed();
                } finally {
                    restore.run();
                }
            });
        } catch (RuntimeException | Error exception) {
            restore.run();
            throw exception;
        }
    }
}
