package dev.swarmmobs.gametest;

import dev.swarmmobs.SwarmMobs;
import dev.swarmmobs.agent.SwarmAgentState;
import dev.swarmmobs.algorithm.SwarmPathBudgetRegistry;
import dev.swarmmobs.algorithm.SwarmNavigationCommandTelemetry;
import dev.swarmmobs.config.SwarmConfig;
import dev.swarmmobs.data.SwarmAttachments;
import dev.swarmmobs.debug.ServerTickSampler;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/** Moving, real-entity load fixtures. No zero-speed actors or synthetic path results. */
public final class SwarmMovementScaleGameTests {
    private static final String TEMPLATE = "empty32x4x32";
    private static final int SAMPLE_TICKS = 200;

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_live_scale_20", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 240)
    public static void liveTwentyMobNavigation(GameTestHelper helper) {
        runScale(helper, 20);
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_live_scale_50", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 240)
    public static void liveFiftyMobNavigation(GameTestHelper helper) {
        runScale(helper, 50);
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_live_scale_100", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 240)
    public static void liveHundredMobNavigation(GameTestHelper helper) {
        runScale(helper, 100);
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_live_endurance_100", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 1260)
    public static void liveHundredMobMovingTargetEndurance(GameTestHelper helper) {
        runScale(helper, 100, 1200, true);
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_live_dense_200", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 660)
    public static void liveTwoHundredMobDenseNavigation(GameTestHelper helper) {
        runScale(helper, 200, 600, true);
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_live_dense_300", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 660)
    public static void liveThreeHundredMobDenseNavigation(GameTestHelper helper) {
        runScale(helper, 300, 600, true);
    }

    private static void runScale(GameTestHelper helper, int count) {
        runScale(helper, count, SAMPLE_TICKS, false);
    }

    private static void runScale(GameTestHelper helper, int count, int sampleTicks,
            boolean movingTarget) {
        var level = helper.getLevel();
        var server = level.getServer();
        boolean enabled = SwarmConfig.ENABLED.get();
        boolean division = SwarmConfig.DIVISION_OF_LABOR_ENABLED.get();
        var handle = SwarmRuntimeGameTests.createTickingTestPlayer(helper, GameType.SURVIVAL);
        var player = handle.player();
        List<PathfinderMob> mobs = new ArrayList<>(count);
        List<Vec3> starts = new ArrayList<>(count);
        Runnable cleanup = () -> {
            ServerTickSampler.stop(server);
            for (PathfinderMob mob : mobs) mob.discard();
            handle.close();
            SwarmConfig.ENABLED.set(enabled);
            SwarmConfig.DIVISION_OF_LABOR_ENABLED.set(division);
        };

        try {
            SwarmConfig.ENABLED.set(true);
            SwarmConfig.DIVISION_OF_LABOR_ENABLED.set(true);
            for (int x = 0; x < 32; x++) {
                for (int z = 0; z < 32; z++) {
                    helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                }
            }
            Vec3 target = helper.absoluteVec(new Vec3(16.5, 1.0, 4.5));
            player.setPos(target.x, target.y, target.z);
            player.setNoGravity(true);
            player.setInvulnerable(true);

            for (int i = 0; i < count; i++) {
                int columns = count > 200 ? 25 : count > 100 ? 20 : 10;
                int x = count > 100 ? 3 + i % columns : 7 + (i % columns) * 2;
                int z = (count > 200 ? 7 : 11) + (i / columns) * 2;
                BlockPos spawn = new BlockPos(x, 1, z);
                PathfinderMob mob = switch (i % 4) {
                    case 0 -> helper.spawn(EntityType.ZOMBIE, spawn);
                    case 1 -> helper.spawn(EntityType.SPIDER, spawn);
                    case 2 -> helper.spawn(EntityType.SKELETON, spawn);
                    default -> helper.spawn(EntityType.CREEPER, spawn);
                };
                mobs.add(mob);
                starts.add(mob.position());
                mob.setInvulnerable(true);
                mob.setTarget(player);
            }

            var budgetBefore = SwarmPathBudgetRegistry.snapshot(level);
            var commandBefore = SwarmNavigationCommandTelemetry.snapshot(level);
            ServerTickSampler.start(server);
            int[] checkpointPeakNeighbors = {0};
            if (movingTarget) {
                // Fixed in-arena waypoints keep the player on the floor.
                // These are real player positions, not synthetic observations.
                double[][] points = {{25.5, 5.5}, {25.5, 25.5},
                        {5.5, 25.5}, {5.5, 5.5}};
                for (int t = 100; t < sampleTicks; t += 100) {
                    final int at = t;
                    final double[] point = points[(t / 100 - 1) % points.length];
                    helper.runAfterDelay(at, () -> {
                        Vec3 next = helper.absoluteVec(new Vec3(point[0], 1.0, point[1]));
                        player.setPos(next.x, next.y, next.z);
                        int living = 0, tracking = 0, navigating = 0, neighbors = 0;
                        for (PathfinderMob mob : mobs) {
                            if (!mob.isAlive()) continue;
                            living++;
                            var state = mob.getData(SwarmAttachments.AGENT_STATE.get());
                            if (player.getUUID().equals(state.targetId())) tracking++;
                            if (!mob.getNavigation().isDone()) navigating++;
                            neighbors = Math.max(neighbors, state.neighborCount());
                        }
                        checkpointPeakNeighbors[0] = Math.max(checkpointPeakNeighbors[0], neighbors);
                        System.out.printf(Locale.ROOT,
                                "SWARM_ENDURANCE_CHECKPOINT mobs=%d tick=%d alive=%d tracking=%d navigating=%d maxNeighbors=%d%n",
                                count, at, living, tracking, navigating, neighbors);
                    });
                }
            }
            helper.runAfterDelay(sampleTicks, () -> {
                try {
                    int alive = 0, moved = 0, targeted = 0, activeNavigation = 0;
                    int nearPlannedPoint = 0, peakNeighbors = checkpointPeakNeighbors[0];
                    int livingTargeted = 0;
                    long queries = 0, rejections = 0, roleChanges = 0;
                    long acceptedCommands = 0, arrivedWaypoints = 0;
                    long formationSlotSwitches = 0, specializationSwitches = 0;
                    double totalDisplacement = 0.0;
                    Map<String, SpeciesMetrics> bySpecies = new java.util.TreeMap<>();
                    for (int i = 0; i < mobs.size(); i++) {
                        PathfinderMob mob = mobs.get(i);
                        SwarmAgentState state = mob.getData(SwarmAttachments.AGENT_STATE.get());
                        Vec3 start = starts.get(i);
                        SpeciesMetrics species = bySpecies.computeIfAbsent(
                                mob.getType().toString(), ignored -> new SpeciesMetrics());
                        species.total++;
                        double displacement = Math.hypot(mob.getX() - start.x, mob.getZ() - start.z);
                        if (displacement > 0.75) { moved++; species.moved++; }
                        totalDisplacement += displacement;
                        species.displacement += displacement;
                        if (mob.isAlive()) { alive++; species.alive++; }
                        if (player.getUUID().equals(state.targetId())) {
                            targeted++;
                            species.targeted++;
                            if (mob.isAlive()) livingTargeted++;
                        }
                        if (mob.isAlive() && !mob.getNavigation().isDone()) { activeNavigation++; species.activeNavigation++; }
                        if (mob.isAlive() && state.hasDestination()
                                && Math.hypot(mob.getX() - state.destinationX(),
                                        mob.getZ() - state.destinationZ()) <= 1.5) {
                            nearPlannedPoint++;
                        }
                        peakNeighbors = Math.max(peakNeighbors, state.neighborCount());
                        queries += state.plannerPathQueryCount();
                        rejections += state.navigationCommandRejections();
                        roleChanges += state.roleReassignmentCount();
                        formationSlotSwitches += state.formationSlotSwitchCount();
                        specializationSwitches += state.specializationSwitchCount();
                        species.roleChanges += state.roleReassignmentCount();
                        species.formationSlotSwitches += state.formationSlotSwitchCount();
                        species.specializationSwitches += state.specializationSwitchCount();
                        species.rejections += state.navigationCommandRejections();
                        species.pathQueries += state.plannerPathQueryCount();
                        acceptedCommands += state.waypointExecution().acceptedCommands();
                        arrivedWaypoints += state.waypointExecution().arrivedWaypoints();
                        species.accepted += state.waypointExecution().acceptedCommands();
                        species.arrivals += state.waypointExecution().arrivedWaypoints();
                    }
                    var budgetAfter = SwarmPathBudgetRegistry.snapshot(level);
                    var commandAfter = SwarmNavigationCommandTelemetry.snapshot(level);
                    String tickReport = ServerTickSampler.report(server);
                    ServerTickSampler.stop(server);
                    System.out.printf(Locale.ROOT,
                            "SWARM_LIVE_SCALE mobs=%d ticks=%d alive=%d moved=%d targeted=%d activeNavigation=%d nearCurrentPlan=%d meanDisplacement=%.3f maxNeighborsAtSample=%d pathEvidenceQueries=%d commandRejections=%d roleChanges=%d formationSlotSwitches=%d specializationSwitches=%d acceptedCommands=%d arrivedWaypoints=%d navIssued=%d navSkipped=%d navDoneRetry=%d navActiveRefresh=%d levelGranted=%d levelDeferred=%d%n",
                            count, sampleTicks, alive, moved, targeted, activeNavigation,
                            nearPlannedPoint, totalDisplacement / count, peakNeighbors,
                            queries, rejections, roleChanges, formationSlotSwitches,
                            specializationSwitches, acceptedCommands, arrivedWaypoints,
                            commandAfter.issued() - commandBefore.issued(),
                            commandAfter.skipped() - commandBefore.skipped(),
                            commandAfter.retryDone() - commandBefore.retryDone(),
                            commandAfter.periodicRefresh() - commandBefore.periodicRefresh(),
                            budgetAfter.reservationsGranted() - budgetBefore.reservationsGranted(),
                            budgetAfter.reservationsDeferred() - budgetBefore.reservationsDeferred());
                    System.out.println("SWARM_LIVE_SCALE " + count + " " + tickReport);
                    System.out.printf(Locale.ROOT,
                            "SWARM_LIVING_TRACKING mobs=%d alive=%d tracking=%d%n",
                            count, alive, livingTargeted);
                    bySpecies.forEach((name, sample) -> System.out.printf(Locale.ROOT,
                            "SWARM_SPECIES mobs=%s count=%d alive=%d moved=%d targeted=%d activeNavigation=%d meanDisplacement=%.3f acceptedCommands=%d arrivedWaypoints=%d roleChanges=%d formationSlotSwitches=%d specializationSwitches=%d pathQueries=%d commandRejections=%d%n",
                            name, sample.total, sample.alive, sample.moved, sample.targeted,
                            sample.activeNavigation, sample.displacement / sample.total,
                            sample.accepted, sample.arrivals, sample.roleChanges,
                            sample.formationSlotSwitches, sample.specializationSwitches,
                            sample.pathQueries, sample.rejections));

                    // Smoke-test physical movement and local neighbor bounds.
                    // Near-current-plan is not proof of completion of a historical plan.
                    // Native Creeper removal is allowed; never require every mob to survive.
                    if (moved < Math.max(2, count / 5)) {
                        helper.fail("Too few real mobs moved: " + moved + "/" + count);
                        return;
                    }
                    if (movingTarget && (alive == 0 || activeNavigation == 0
                            || targeted < Math.max(2, count / 5)
                            || livingTargeted * 5 < alive * 4)) {
                        helper.fail("Moving-target navigation lost activity: alive=" + alive
                                + " activeNavigation=" + activeNavigation + " targeted=" + targeted
                                + " livingTargeted=" + livingTargeted);
                        return;
                    }
                    if (peakNeighbors > SwarmConfig.MAX_NEIGHBORS.get()) {
                        helper.fail("Neighbor cap exceeded: " + peakNeighbors);
                        return;
                    }
                    if (arrivedWaypoints > acceptedCommands) {
                        helper.fail("Waypoint arrival counter exceeded real accepted commands");
                        return;
                    }
                    if (budgetAfter.reservedTokens() > budgetAfter.tokenLimit()) {
                        helper.fail("Path evidence cap exceeded");
                        return;
                    }
                    helper.succeed();
                } finally {
                    cleanup.run();
                }
            });
        } catch (RuntimeException | Error exception) {
            cleanup.run();
            throw exception;
        }
    }

    private static final class SpeciesMetrics {
        int total, alive, moved, targeted, activeNavigation;
        long accepted, arrivals, roleChanges, formationSlotSwitches,
                specializationSwitches, pathQueries, rejections;
        double displacement;
    }

    private SwarmMovementScaleGameTests() {}
}
