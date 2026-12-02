package dev.swarmmobs.gametest;

import dev.swarmmobs.SwarmMobs;
import dev.swarmmobs.agent.SwarmAgentState;
import dev.swarmmobs.algorithm.SwarmPathBudgetRegistry;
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
import java.util.Locale;

/** Moving, real-entity load fixtures. No zero-speed actors or synthetic path results. */
public final class SwarmMovementScaleGameTests {
    private static final String TEMPLATE = "empty32x4x32";
    private static final int SAMPLE_TICKS = 80;

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_live_scale_20", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 120)
    public static void liveTwentyMobNavigation(GameTestHelper helper) {
        runScale(helper, 20);
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_live_scale_50", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 120)
    public static void liveFiftyMobNavigation(GameTestHelper helper) {
        runScale(helper, 50);
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "swarm_live_scale_100", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 120)
    public static void liveHundredMobNavigation(GameTestHelper helper) {
        runScale(helper, 100);
    }

    private static void runScale(GameTestHelper helper, int count) {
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
                int x = 7 + (i % 10) * 2;
                int z = 11 + (i / 10) * 2;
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
            ServerTickSampler.start(server);
            helper.runAfterDelay(SAMPLE_TICKS, () -> {
                try {
                    int alive = 0, moved = 0, targeted = 0, activeNavigation = 0;
                    int nearPlannedPoint = 0, peakNeighbors = 0;
                    long queries = 0, rejections = 0, roleChanges = 0;
                    long acceptedCommands = 0, arrivedWaypoints = 0;
                    double totalDisplacement = 0.0;
                    for (int i = 0; i < mobs.size(); i++) {
                        PathfinderMob mob = mobs.get(i);
                        SwarmAgentState state = mob.getData(SwarmAttachments.AGENT_STATE.get());
                        Vec3 start = starts.get(i);
                        double displacement = Math.hypot(mob.getX() - start.x, mob.getZ() - start.z);
                        if (displacement > 0.75) moved++;
                        totalDisplacement += displacement;
                        if (mob.isAlive()) alive++;
                        if (player.getUUID().equals(state.targetId())) targeted++;
                        if (mob.isAlive() && !mob.getNavigation().isDone()) activeNavigation++;
                        if (mob.isAlive() && state.hasDestination()
                                && Math.hypot(mob.getX() - state.destinationX(),
                                        mob.getZ() - state.destinationZ()) <= 1.5) {
                            nearPlannedPoint++;
                        }
                        peakNeighbors = Math.max(peakNeighbors, state.neighborCount());
                        queries += state.plannerPathQueryCount();
                        rejections += state.navigationCommandRejections();
                        roleChanges += state.roleReassignmentCount();
                        acceptedCommands += state.waypointExecution().acceptedCommands();
                        arrivedWaypoints += state.waypointExecution().arrivedWaypoints();
                    }
                    var budgetAfter = SwarmPathBudgetRegistry.snapshot(level);
                    ServerTickSampler.stop(server);
                    System.out.printf(Locale.ROOT,
                            "SWARM_LIVE_SCALE mobs=%d ticks=%d alive=%d moved=%d targeted=%d activeNavigation=%d nearCurrentPlan=%d meanDisplacement=%.3f maxNeighborsAtSample=%d pathEvidenceQueries=%d commandRejections=%d roleChanges=%d acceptedCommands=%d arrivedWaypoints=%d levelGranted=%d levelDeferred=%d%n",
                            count, SAMPLE_TICKS, alive, moved, targeted, activeNavigation,
                            nearPlannedPoint, totalDisplacement / count, peakNeighbors,
                            queries, rejections, roleChanges, acceptedCommands, arrivedWaypoints,
                            budgetAfter.reservationsGranted() - budgetBefore.reservationsGranted(),
                            budgetAfter.reservationsDeferred() - budgetBefore.reservationsDeferred());
                    System.out.println("SWARM_LIVE_SCALE " + count + " " + ServerTickSampler.report(server));

                    // Smoke-test physical movement and local neighbor bounds.
                    // Near-current-plan is not proof of completion of a historical plan.
                    // Native Creeper removal is allowed; never require every mob to survive.
                    if (moved < Math.max(2, count / 5)) {
                        helper.fail("Too few real mobs moved: " + moved + "/" + count);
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

    private SwarmMovementScaleGameTests() {}
}
