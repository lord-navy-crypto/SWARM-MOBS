package dev.swarmmobs.goal;

import dev.swarmmobs.agent.SwarmAgentProfile;
import dev.swarmmobs.agent.SwarmAgentProfiles;
import dev.swarmmobs.agent.SwarmAgentState;
import dev.swarmmobs.agent.SwarmAgentArchetype;
import dev.swarmmobs.agent.SwarmBehaviorMode;
import dev.swarmmobs.agent.SwarmNavigationMode;
import dev.swarmmobs.agent.SwarmPlannerContext;
import dev.swarmmobs.algorithm.SwarmCongestionPolicy;
import dev.swarmmobs.algorithm.SwarmPathBudgetRegistry;
import dev.swarmmobs.algorithm.SwarmPathProbePolicy;
import dev.swarmmobs.algorithm.SwarmNavigationCommandPolicy;
import dev.swarmmobs.algorithm.SwarmNavigationAcceptancePolicy;
import dev.swarmmobs.algorithm.SwarmNavigationProgressPolicy;
import dev.swarmmobs.algorithm.SwarmNavigationEpisodePolicy;
import dev.swarmmobs.algorithm.SwarmOptionalWaypointProgressPolicy;
import dev.swarmmobs.algorithm.SwarmOptionalGameWaypointCommitmentPolicy;
import dev.swarmmobs.algorithm.SwarmNavigationCommandTelemetry;
import dev.swarmmobs.algorithm.SwarmMovementPolicy;
import dev.swarmmobs.algorithm.SwarmLocalPlannerPolicy;
import dev.swarmmobs.algorithm.SwarmPathEvidencePolicy;
import dev.swarmmobs.algorithm.SwarmNavigationRecoveryPolicy;
import dev.swarmmobs.algorithm.SwarmSpeciesNavigationPolicy;
import dev.swarmmobs.algorithm.SwarmSpiderTerrainPolicy;
import dev.swarmmobs.algorithm.SwarmRouteFailureCause;
import dev.swarmmobs.algorithm.SwarmRouteFailureRegistry;
import dev.swarmmobs.algorithm.SwarmRecoveryCandidatePolicy;
import dev.swarmmobs.algorithm.SwarmRangedHandoffPolicy;
import dev.swarmmobs.algorithm.SwarmZombieFlankHandoffPolicy;
import dev.swarmmobs.algorithm.SwarmCrowdWaypointWorldPolicy;
import dev.swarmmobs.algorithm.SwarmCreeperHandoffPolicy;
import dev.swarmmobs.algorithm.SwarmObstacleAvoidancePolicy;
import dev.swarmmobs.algorithm.SwarmVerticalRoutePolicy;
import dev.swarmmobs.algorithm.SwarmObstacleHoldPolicy;
import dev.swarmmobs.algorithm.SwarmObstacleProbeCadencePolicy;
import dev.swarmmobs.algorithm.SwarmCombatPlanner.Vec2;
import dev.swarmmobs.algorithm.TargetObservation;
import dev.swarmmobs.config.SwarmConfig;
import dev.swarmmobs.data.SwarmAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * Owns movement while a supported swarm member is repositioning.
 *
 * Assault agents yield near the target so vanilla melee can dominate.
 * Ranged-support agents yield when they reach their planned support destination so
 * vanilla ranged-combat goals can take over.
 */
public final class SwarmApproachGoal extends Goal {
    private static final double[] OBSTACLE_LATERAL_SCALES = {0.75, -0.75, 1.50, -1.50};

    private record VerticalRouteCandidate(double y, BlockPos position) {}

    // Combat bridges own priority 0 only inside their bounded engagement
    // envelopes; the swarm MOVE goal remains responsible for approach outside.
    private final PathfinderMob mob;
    private double progressSampleX;
    private double progressSampleZ;
    private double progressSampleY;
    private double progressSampleCommandY = Double.NaN;
    private long progressSampleTick = Long.MIN_VALUE;
    private double progressSampleDestinationX;
    private double progressSampleDestinationZ;
    private boolean progressSampleHasDestination;
    // Separate from long-term obstacle recovery: short attack-related
    // waypoints need proof of progress before their 18/30-tick leases end.
    private long optionalSampleTick = Long.MIN_VALUE;
    private double optionalSampleDistance;
    private double optionalSampleWaypointX;
    private double optionalSampleWaypointZ;
    private boolean optionalSampleSkeleton;
    private boolean recoveryActive;
    private double recoveryX;
    private double recoveryZ;
    private long recoveryUntilTick = Long.MIN_VALUE;
    private double recoveryPlanAnchorX;
    private double recoveryPlanAnchorZ;
    private UUID activeEpisodeTarget;
    private SwarmBehaviorMode activeEpisodeMode;
    private boolean activeEpisodeKnown;
    private boolean commandIssued;
    private long lastCommandTick = Long.MIN_VALUE;
    private double lastCommandX;
    private double lastCommandY;
    private double lastCommandZ;
    private double lastCommandSpeed;
    // Navigation.moveTo can reject a proposed command. An attempted route is
    // never progress evidence; remember the last rejected destination
    // across Goal stop/start to avoid per-tick pathfinding thrash.
    private long lastRejectedTick = Long.MIN_VALUE;
    private double lastRejectedX;
    private double lastRejectedY;
    private double lastRejectedZ;
    private boolean obstacleDetourActive;
    private double obstacleDetourX;
    private double obstacleDetourY = Double.NaN;
    private double obstacleDetourZ;
    private long obstacleDetourUntilTick = Long.MIN_VALUE;
    private long lastObstacleProbeTick = Long.MIN_VALUE;
    private double lastObstacleProbeDestinationX;
    private double lastObstacleProbeDestinationZ;

    public SwarmApproachGoal(PathfinderMob mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!SwarmConfig.ENABLED.get() || !SwarmAgentProfiles.isSupported(mob)
                || mob.isNoAi() || !mob.isAlive()
                || (mob.getTarget() != null && mob.getTarget().isAlive()
                    && !(mob.getTarget() instanceof Player))) {
            return false;
        }

        // A hunter with a clear firing lane or a direct assault window
        // must not lose MOVE to a decorative formation waypoint.
        if (mob instanceof dev.swarmmobs.playerhunter.PlayerHunter hunter
                && mob.getTarget() instanceof Player target && validTarget(target)
                && hunter.prefersDirectEngagement(target)) return false;

        SwarmAgentState state = mob.getData(SwarmAttachments.AGENT_STATE.get());
        // An active native fuse owns movement even if the swarm observation
        // has expired or the planner is currently searching.
        if (mob instanceof Creeper creeper
                && (creeper.isIgnited() || creeper.getSwellDir() > 0)) {
            return false;
        }

        if (!state.hasDestination() || state.targetId() == null) {
            return false;
        }

        // A native target change can occur between planner ticks. Never let
        // the previous player's route hold MOVE against the new target.
        if (mob.getTarget() instanceof Player current
                && (!validTarget(current) || !state.targetId().equals(current.getUUID()))) {
            return false;
        }

        if (state.behaviorMode() == SwarmBehaviorMode.SEARCH) {
            double tolerance = SwarmConfig.SEARCH_ARRIVAL_TOLERANCE.get();
            TargetObservation observation = state.targetObservation();
            double searchY = observation != null && observation.hasFinitePosition()
                    ? observation.y() : mob.getY();
            return mob.distanceToSqr(
                    state.destinationX(), searchY, state.destinationZ()
            ) > tolerance * tolerance;
        }

        if (mob instanceof Creeper creeper
                && creeper.getTarget() instanceof Player target
                && validTarget(target)
                && state.targetId().equals(target.getUUID())
                && SwarmCreeperHandoffPolicy.shouldYieldToSwell(
                        state.directObservation(),
                        true,
                        creeper.hasLineOfSight(target),
                        creeper.distanceToSqr(target),
                        SwarmCreeperSwellGoal.HANDOFF_DISTANCE,
                        creeper.getSwellDir(),
                        creeper.isIgnited()
                )) {
            return false;
        }

        SwarmAgentProfile profile = SwarmAgentProfiles.profile(mob);
        if (profile.archetype() == SwarmAgentArchetype.RANGED_SUPPORT) {
            if (state.rangedSpacingActive()
                    && mob.level() instanceof ServerLevel gameLevel) {
                state.expireRangedSpacing(gameLevel.getGameTime());
            }
            // A verified clear shot inside the normal bow envelope wins
            // over optional spacing. Never let decorative repositioning
            // starve the real Minecraft Skeleton bow attack.
            if (mob.getTarget() instanceof Player target
                    && validTarget(target)
                    && state.bowLaneClear()
                    && SwarmRangedHandoffPolicy.shouldYieldToVanilla(
                            state.directObservation(),
                            state.targetId().equals(target.getUUID()),
                            mob.hasLineOfSight(target),
                            mob.distanceToSqr(target),
                            SwarmSkeletonBowGoal.HANDOFF_DISTANCE
                    )) {
                if (state.rangedSpacingActive()) {
                    state.updateRangedSpacing(false, mob.level().getGameTime());
                }
                return false;
            }
            if (state.rangedSpacingActive()) {
                return mob.distanceToSqr(state.destinationX(), mob.getY(),
                        state.destinationZ()) > 0.75 * 0.75;
            }

            double tolerance = Math.max(0.5, profile.arrivalTolerance());
            return mob.distanceToSqr(
                    state.destinationX(),
                    mob.getY(),
                    state.destinationZ()
            ) > tolerance * tolerance;
        }

        // Creepers are not melee attackers: keep swarm movement active until the
        // exact fuse handoff boundary. Using the generic melee release distance
        // here creates a dead zone where MOVE can yield before SwellGoal is eligible.
        double release = mob instanceof Creeper
                ? SwarmCreeperSwellGoal.HANDOFF_DISTANCE
                : SwarmConfig.RELEASE_TO_VANILLA_DISTANCE.get();

        if (mob.getTarget() instanceof Player target
                && validTarget(target)
                && state.targetId().equals(target.getUUID())) {
            if (!mob.hasLineOfSight(target)) {
                return true;
            }
            if (state.directObservation()) {
                // Flank-assigned Zombies get a small local completion window
                // before vanilla melee takes over. At <=2.5 blocks, melee
                // ALWAYS wins so game tactical movement cannot disable attacks.
                if (mob instanceof net.minecraft.world.entity.monster.Zombie
                        && SwarmZombieFlankHandoffPolicy.finishWaypointBeforeMelee(
                            state.role(), true, true,
                            mob.distanceToSqr(target),
                            mob.distanceToSqr(state.destinationX(), mob.getY(),
                                    state.destinationZ()),
                            release)
                        && mob.level() instanceof ServerLevel gameLevel
                        && state.canUseZombieFlankWaypoint(
                                state.destinationX(), state.destinationZ(),
                                gameLevel.getGameTime())
                        && SwarmCrowdWaypointWorldPolicy.locallyTraversable(
                                gameLevel, mob.getY(),
                                new Vec2(state.destinationX(), state.destinationZ()))
                        && state.allowShortZombieFlank(gameLevel.getGameTime())) {
                    return true;
                }
                // Failed / expired optional flank never blocks vanilla melee.
                state.clearShortZombieFlank();
                return mob.distanceToSqr(target) > release * release;
            }
        }

        TargetObservation observation = state.targetObservation();
        if (observation == null || !observation.hasFinitePosition()) {
            return false;
        }

        return mob.distanceToSqr(
                observation.x(),
                observation.y(),
                observation.z()
        ) > release * release;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        // A reused Goal object may have finished under another target.
        activeEpisodeKnown = false;
        refreshMovementEpisode();
        commandIssued = false;
        resetProgressSample();
        resetOptionalProgressSample();
        moveToLatestPlan();
    }

    @Override
    public void tick() {
        refreshMovementEpisode();
        observeWaypointExecution(mob.getData(SwarmAttachments.AGENT_STATE.get()));
        if (updateOptionalWaypointProgress()) return;
        updateRecoveryState();

        if (mob.tickCount % 3 == 0 || mob.getNavigation().isDone()) {
            moveToLatestPlan();
        }
    }

    @Override
    public void stop() {
        observeWaypointExecution(mob.getData(SwarmAttachments.AGENT_STATE.get()));
        mob.getNavigation().stop();
        if (mob.level() instanceof ServerLevel level) {
            SwarmPathBudgetRegistry.cancel(level, mob);
        }
        recoveryActive = false;
        recoveryUntilTick = Long.MIN_VALUE;
        obstacleDetourActive = false;
        obstacleDetourY = Double.NaN;
        obstacleDetourUntilTick = Long.MIN_VALUE;
        lastObstacleProbeTick = Long.MIN_VALUE;
        activeEpisodeKnown = false;
        activeEpisodeTarget = null;
        activeEpisodeMode = null;
        mob.getData(SwarmAttachments.AGENT_STATE.get()).clearNavigationTelemetry();
        progressSampleTick = Long.MIN_VALUE;
        resetOptionalProgressSample();
        commandIssued = false;
        lastCommandTick = Long.MIN_VALUE;
    }

    /**
     * The Goal may remain selected while the target ID or SEARCH/ENGAGE mode
     * changes. Retaining old recovery waypoints can keep an NPC following
     * an obsolete route.
     */
    private void refreshMovementEpisode() {
        SwarmAgentState state = mob.getData(SwarmAttachments.AGENT_STATE.get());
        UUID target = state.targetId();
        SwarmBehaviorMode mode = state.behaviorMode();
        boolean changed = SwarmNavigationEpisodePolicy.changed(
                activeEpisodeKnown, activeEpisodeTarget, activeEpisodeMode,
                target, mode);
        if (changed) {
            clearObsoleteNavigation(state);
            state.recordNavigationEpisodeReset();
        }
        activeEpisodeTarget = target;
        activeEpisodeMode = mode;
        activeEpisodeKnown = true;
    }

    private void clearObsoleteNavigation(SwarmAgentState state) {
        recoveryActive = false;
        recoveryUntilTick = Long.MIN_VALUE;
        obstacleDetourActive = false;
        obstacleDetourY = Double.NaN;
        obstacleDetourUntilTick = Long.MIN_VALUE;
        lastObstacleProbeTick = Long.MIN_VALUE;
        commandIssued = false;
        lastCommandTick = Long.MIN_VALUE;
        lastRejectedTick = Long.MIN_VALUE;
        mob.getNavigation().stop();
        if (mob.level() instanceof ServerLevel level) {
            SwarmPathBudgetRegistry.cancel(level, mob);
        }
        state.clearNavigationTelemetry();
        state.clearRecentNavigationPathFailure();
        resetProgressSample();
        resetOptionalProgressSample();
    }

    /**
     * An optional game positioning move should make actual progress toward
     * its waypoint. Moving sideways in place or repeatedly receiving an
     * impossible path must not hold the native bow/melee MOVE handoff.
     * Only the existing planned destination and physical mob position are
     * consulted, with no extra pathfinding or entity queries.
     */
    private boolean updateOptionalWaypointProgress() {
        if (!(mob.level() instanceof ServerLevel level)) return false;
        SwarmAgentState state = mob.getData(SwarmAttachments.AGENT_STATE.get());
        boolean skeleton = state.rangedSpacingActive()
                && SwarmAgentProfiles.profile(mob).archetype()
                        == SwarmAgentArchetype.RANGED_SUPPORT;
        boolean zombie = mob instanceof Zombie && state.shortZombieFlankActive();
        if ((!skeleton && !zombie) || !state.hasDestination()
                || !commandIssued || recoveryActive || obstacleDetourActive) {
            resetOptionalProgressSample();
            return false;
        }

        double x = state.destinationX();
        double z = state.destinationZ();
        // A planner may change its proposed game point while the path query
        // is deferred or the old PathNavigation command is still running.
        // Comparing movement against an unissued target is not stall proof.
        if (!SwarmOptionalWaypointProgressPolicy.matchesCommand(
                commandIssued, x, z, lastCommandX, lastCommandZ)) {
            resetOptionalProgressSample();
            return false;
        }
        // Compare both ends of the observation against one physical command
        // anchor. A refresh of that same command cannot postpone the sample.
        x = lastCommandX;
        z = lastCommandZ;
        long tick = level.getGameTime();
        double shifted = Math.hypot(x - optionalSampleWaypointX,
                z - optionalSampleWaypointZ);
        if (SwarmOptionalWaypointProgressPolicy.needsNewSample(
                tick, optionalSampleTick, optionalSampleSkeleton == skeleton, shifted)) {
            beginOptionalProgressSample(tick, x, z,
                    Math.hypot(x - mob.getX(), z - mob.getZ()), skeleton);
            return false;
        }
        double remaining = Math.hypot(optionalSampleWaypointX - mob.getX(),
                optionalSampleWaypointZ - mob.getZ());
        var decision = SwarmOptionalWaypointProgressPolicy.assess(
                tick, optionalSampleTick, optionalSampleDistance, remaining,
                shifted, mob.getNavigation().isDone());
        if (decision == SwarmOptionalWaypointProgressPolicy.Decision.RESET
                || decision == SwarmOptionalWaypointProgressPolicy.Decision.PROGRESS) {
            beginOptionalProgressSample(tick, x, z,
                    Math.hypot(x - mob.getX(), z - mob.getZ()), skeleton);
            return false;
        }
        if (decision == SwarmOptionalWaypointProgressPolicy.Decision.ARRIVED) {
            resetOptionalProgressSample();
            return false;
        }
        if (decision != SwarmOptionalWaypointProgressPolicy.Decision.STALLED) {
            return false;
        }

        boolean stopped = skeleton
                ? state.failRangedSpacingForNoProgress(tick)
                : state.failShortZombieFlankForNoProgress(tick);
        resetOptionalProgressSample();
        if (!stopped) return false;
        mob.getNavigation().stop();
        SwarmPathBudgetRegistry.cancel(level, mob);
        state.clearNavigationTelemetry();
        resetProgressSample();
        commandIssued = false;
        lastCommandTick = Long.MIN_VALUE;
        return true;
    }

    private void beginOptionalProgressSample(long tick, double x, double z,
            double distance, boolean skeleton) {
        optionalSampleTick = tick;
        optionalSampleWaypointX = x;
        optionalSampleWaypointZ = z;
        optionalSampleDistance = distance;
        optionalSampleSkeleton = skeleton;
    }

    private void resetOptionalProgressSample() {
        optionalSampleTick = Long.MIN_VALUE;
    }

    private void moveToLatestPlan() {
        SwarmAgentState state = mob.getData(SwarmAttachments.AGENT_STATE.get());
        if (!state.hasDestination()) {
            return;
        }

        double targetY = mob.getY();
        if (state.directObservation() && mob.getTarget() instanceof Player target) {
            targetY = target.getY();
        } else {
            TargetObservation observation = state.targetObservation();
            if (observation != null && observation.hasFinitePosition()) {
                targetY = observation.y();
            }
        }

        // These are *local* game squares, not the player's block. A
        // Skeleton sidestep or Zombie microflank must not inherit a player's
        // different Y elevation (e.g. a raised platform across a wall).
        boolean localReposition = state.rangedSpacingActive()
                || state.routeSpacingPlanned()
                || (mob instanceof Zombie
                        && (state.shortZombieFlankActive()
                                || state.zombieBowLaneYieldPlanned()));
        targetY = SwarmOptionalGameWaypointCommitmentPolicy.chooseNavigationHeight(
                localReposition, mob.getY(), targetY);

        double confidence = 1.0;
        if (mob.level() instanceof ServerLevel level) {
            confidence = state.targetConfidence(
                    level.getGameTime(),
                    SwarmConfig.TARGET_MEMORY_TICKS.get()
            );
        }

        SwarmAgentProfile profile = SwarmAgentProfiles.profile(mob);
        double behaviorSpeedFactor = SwarmMovementPolicy.speedFactor(
                state.behaviorMode(),
                confidence,
                SwarmConfig.STALE_TARGET_MIN_SPEED_FACTOR.get(),
                SwarmConfig.SEARCH_SPEED_FACTOR.get()
        );
        double speed = SwarmConfig.MOVE_SPEED.get()
                * profile.moveSpeedMultiplier()
                * behaviorSpeedFactor;

        double navigationX = recoveryActive ? recoveryX : state.destinationX();
        double navigationY = targetY;
        double navigationZ = recoveryActive ? recoveryZ : state.destinationZ();

        if (!recoveryActive && mob.level() instanceof ServerLevel level) {
            long gameTick = level.getGameTime();

            boolean obstacleAvoidanceEnabled =
                    SwarmConfig.NAV_OBSTACLE_AVOIDANCE_ENABLED.get();
            if (!obstacleAvoidanceEnabled) {
                lastObstacleProbeTick = Long.MIN_VALUE;
                if (obstacleDetourActive) {
                    obstacleDetourActive = false;
                    obstacleDetourY = Double.NaN;
                    obstacleDetourUntilTick = Long.MIN_VALUE;
                }
            }

            if (obstacleDetourActive) {
                double detourY = Double.isFinite(obstacleDetourY)
                        ? obstacleDetourY
                        : targetY;
                double detourDistance = Math.sqrt(
                        mob.distanceToSqr(obstacleDetourX, detourY, obstacleDetourZ)
                );

                obstacleDetourActive = SwarmObstacleHoldPolicy.shouldKeepDetour(
                        gameTick,
                        obstacleDetourUntilTick,
                        detourDistance,
                        SwarmConfig.NAV_OBSTACLE_ARRIVAL_TOLERANCE.get()
                );

                if (obstacleDetourActive) {
                    navigationX = obstacleDetourX;
                    navigationY = detourY;
                    navigationZ = obstacleDetourZ;
                } else {
                    obstacleDetourY = Double.NaN;
                }
            }

            if (!obstacleDetourActive && obstacleAvoidanceEnabled
                    && SwarmObstacleProbeCadencePolicy.shouldProbe(
                            gameTick,
                            lastObstacleProbeTick,
                            lastObstacleProbeDestinationX,
                            lastObstacleProbeDestinationZ,
                            state.destinationX(),
                            state.destinationZ(),
                            SwarmConfig.NAV_OBSTACLE_PROBE_INTERVAL_TICKS.get())) {
                var avoidance = localObstacleAvoidance(
                        level,
                        new Vec2(mob.getX(), mob.getZ()),
                        new Vec2(state.destinationX(), state.destinationZ()),
                        targetY
                );
                if (avoidance == null) {
                    // Evidence budget denied this entire detour episode.
                    // Do not advance the probe clock: retry when budget is available.
                    return;
                }
                lastObstacleProbeTick = gameTick;
                lastObstacleProbeDestinationX = state.destinationX();
                lastObstacleProbeDestinationZ = state.destinationZ();
                if (avoidance.active()) {
                    obstacleDetourActive = true;
                    obstacleDetourX = avoidance.waypoint().x();
                    obstacleDetourY = avoidance.waypointY();
                    obstacleDetourZ = avoidance.waypoint().z();
                    obstacleDetourUntilTick = SwarmObstacleHoldPolicy.holdUntil(
                            gameTick,
                            SwarmConfig.NAV_OBSTACLE_HOLD_TICKS.get()
                    );
                    navigationX = obstacleDetourX;
                    navigationY = Double.isFinite(obstacleDetourY)
                            ? obstacleDetourY
                            : targetY;
                    navigationZ = obstacleDetourZ;
                }
            }
        }

        SwarmNavigationMode navigationMode = recoveryActive
                ? SwarmNavigationMode.RECOVERY
                : obstacleDetourActive
                        ? SwarmNavigationMode.OBSTACLE_DETOUR
                        : SwarmNavigationMode.PLAN;

        state.updateNavigationTelemetry(
                navigationMode,
                navigationX,
                navigationY,
                navigationZ,
                false
        );

        long now = mob.level().getGameTime();
        if (!SwarmNavigationAcceptancePolicy.mayRetry(
                now, lastRejectedTick,
                lastRejectedX, lastRejectedY, lastRejectedZ,
                navigationX, navigationY, navigationZ)) {
            return;
        }

        SwarmNavigationCommandPolicy.Decision decision =
                SwarmNavigationCommandPolicy.Decision.INITIAL;
        if (mob.level() instanceof ServerLevel level) {
            decision = SwarmNavigationCommandPolicy.evaluate(
                    commandIssued,
                    mob.getNavigation().isDone(),
                    now,
                    lastCommandTick,
                    navigationX,
                    navigationY,
                    navigationZ,
                    speed,
                    lastCommandX,
                    lastCommandY,
                    lastCommandZ,
                    lastCommandSpeed
            );
            if (decision == SwarmNavigationCommandPolicy.Decision.SKIP) {
                SwarmNavigationCommandTelemetry.record(level, decision);
                return;
            }
        }

        // PathNavigation may reject a locally walkable endpoint if there is
        // no complete game path. Only a successful moveTo is an ISSUED
        // command and valid evidence for the movement progress watchdog.
        boolean accepted = mob.getNavigation().moveTo(
                navigationX, navigationY, navigationZ, speed);
        if (!accepted) {
            if (mob.level() instanceof ServerLevel failedLevel) {
                SwarmRouteFailureRegistry.reportFailure(failedLevel,
                        SwarmAgentProfiles.profile(mob).archetype(),
                        SwarmRouteFailureCause.NAVIGATION_COMMAND_REJECTED,
                        BlockPos.containing(navigationX, navigationY, navigationZ), now);
            }
            commandIssued = false;
            lastRejectedTick = now;
            lastRejectedX = navigationX;
            lastRejectedY = navigationY;
            lastRejectedZ = navigationZ;
            state.recordNavigationCommandRejection();
            state.waypointExecution().cancel();
            if (navigationMode == SwarmNavigationMode.PLAN) {
                state.recordNavigationPathFailure(now, state.role());
            }
            if (state.rangedSpacingActive()) {
                state.failRangedSpacingForRejectedPath(now);
            } else if (mob instanceof Zombie && state.shortZombieFlankActive()) {
                state.failShortZombieFlankForRejectedPath(now);
            }
            mob.getNavigation().stop();
            // NavigationMode describes the planner's chosen lane (PLAN,
            // OBSTACLE_DETOUR, RECOVERY), not guaranteed PathNavigation
            // acceptance. Keep that real planned mode visible so the
            // detour-toggle GameTest can verify that OFF clears the plan.
            // The failed execution is separately recorded by the rejection
            // counters and commandIssued=false.
            resetProgressSample();
            resetOptionalProgressSample();
            return;
        }
        lastRejectedTick = Long.MIN_VALUE;
        if (mob.level() instanceof ServerLevel acceptedLevel) {
            // Acceptance alone can still be a partial path. Clear only a
            // previous moveTo rejection; stall/path evidence survives until
            // the mob physically reaches this waypoint.
            SwarmRouteFailureRegistry.reportCommandAccepted(acceptedLevel,
                    SwarmAgentProfiles.profile(mob).archetype(),
                    BlockPos.containing(navigationX, navigationY, navigationZ));
        }
        state.waypointExecution().accept(navigationX, navigationY, navigationZ);
        commandIssued = true;
        lastCommandTick = now;
        lastCommandX = navigationX;
        lastCommandY = navigationY;
        lastCommandZ = navigationZ;
        lastCommandSpeed = speed;
        if (navigationMode == SwarmNavigationMode.PLAN
                && state.routeSpacingPlanned()
                && Math.hypot(navigationX - state.destinationX(),
                        navigationZ - state.destinationZ()) <= 0.35) {
            state.recordRouteSpacingAcceptedCommand();
        }
        // Count only an actual game navigator-accepted MOVE directly to the
        // collision-checked Zombie firing-lane waypoint. Detour/recovery
        // commands or a rejected path never masquerade as cooperation.
        if (mob instanceof Zombie
                && navigationMode == SwarmNavigationMode.PLAN
                && state.zombieBowLaneYieldPlanned()
                && Math.hypot(navigationX - state.destinationX(),
                        navigationZ - state.destinationZ()) <= 0.35) {
            state.recordZombieBowLaneYieldAccepted();
        }
        // The legacy per-level issued counter must count only moves the
        // Minecraft navigator actually accepted; failed requests have
        // their own explicit real server telemetry.
        if (mob.level() instanceof ServerLevel level) {
            SwarmNavigationCommandTelemetry.record(level, decision);
        }
    }

    private SwarmObstacleAvoidancePolicy.Avoidance localObstacleAvoidance(
            ServerLevel level,
            Vec2 self,
            Vec2 destination,
            double targetY
    ) {
        Vec2 toTarget = destination.subtract(self);
        double distance = toTarget.length();
        if (distance < 1.0e-9) {
            return new SwarmObstacleAvoidancePolicy.Avoidance(destination, false, 0);
        }

        double lookahead = SwarmConfig.NAV_OBSTACLE_LOOKAHEAD.get();
        var speciesProfile = SwarmSpeciesNavigationPolicy.profile(SwarmAgentProfiles.profile(mob).archetype());
        double lateralDistance = SwarmConfig.NAV_OBSTACLE_LATERAL_DISTANCE.get()
                * speciesProfile.obstacleLateralScale();
        long gameTick = level.getGameTime();
        Vec2 forward = toTarget.scale(1.0 / distance);
        Vec2 left = new Vec2(-forward.z(), forward.x());

        Vec2 frontProbe = self.add(forward.scale(Math.min(distance, lookahead)));
        boolean frontBlocked = isProbeBlocked(level, frontProbe.x(), frontProbe.z());
        if (!frontBlocked) {
            SwarmPathBudgetRegistry.cancel(level, mob);
            return new SwarmObstacleAvoidancePolicy.Avoidance(destination, false, 0);
        }

        // A Spider already owns native wall-climbing navigation. When a bounded
        // vertical face has safe landing clearance, let that navigator climb
        // rather than forcing the generic horizontal detour planner.
        if (canUseSpiderClimbLane(level, frontProbe.x(), frontProbe.z(), targetY)) {
            SwarmPathBudgetRegistry.cancel(level, mob);
            return new SwarmObstacleAvoidancePolicy.Avoidance(destination, false, 0);
        }

        List<Vec2> candidatePoints = new ArrayList<>(OBSTACLE_LATERAL_SCALES.length);
        boolean[] blockedCandidates = new boolean[OBSTACLE_LATERAL_SCALES.length];
        boolean hasUnblockedCandidate = false;
        List<VerticalRouteCandidate> verticalCandidates = new ArrayList<>(2);
        if (SwarmConfig.NAV_PATH_EVIDENCE_ENABLED.get()) {
            for (int attempt = 0; attempt < 2; attempt++) {
                int offset = SwarmVerticalRoutePolicy.candidateOffset(
                        targetY - mob.getY(), attempt);
                double candidateY = Math.floor(mob.getY()) + offset;
                if (isProbeBlockedAtY(
                        level, frontProbe.x(), candidateY, frontProbe.z())) {
                    continue;
                }
                BlockPos candidatePosition = BlockPos.containing(
                        frontProbe.x(), candidateY, frontProbe.z());
                if (SwarmRouteFailureRegistry.shouldAvoid(
                        level, SwarmAgentProfiles.profile(mob).archetype(),
                        candidatePosition, gameTick,
                        speciesProfile.repeatedFailureThreshold(),
                        speciesProfile.failureMemoryTicks())) {
                    continue;
                }
                // Keep both bounded candidates. A geometrically clear point
                // may still be unreachable by Minecraft's native navigator.
                verticalCandidates.add(new VerticalRouteCandidate(
                        candidateY, candidatePosition));
            }
        }
        for (int i = 0; i < OBSTACLE_LATERAL_SCALES.length; i++) {
            Vec2 candidate = frontProbe.add(
                    left.scale(lateralDistance * OBSTACLE_LATERAL_SCALES[i]));
            candidatePoints.add(candidate);
            blockedCandidates[i] = isProbeBlocked(level, candidate.x(), candidate.z())
                    || SwarmRouteFailureRegistry.shouldAvoid(level,
                            SwarmAgentProfiles.profile(mob).archetype(),
                            BlockPos.containing(candidate.x(), mob.getY(), candidate.z()),
                            gameTick, speciesProfile.repeatedFailureThreshold(),
                            speciesProfile.failureMemoryTicks());
            if (!blockedCandidates[i]) hasUnblockedCandidate = true;
        }
        // A blocked candidate never calls createPath. Reserving all four slots
        // wastes the shared per-tick budget and can starve viable candidates.
        int requiredPathQueries = SwarmPathProbePolicy.requiredQueries(
                blockedCandidates, SwarmConfig.NAV_PATH_EVIDENCE_ENABLED.get()
        );
        if (requiredPathQueries > 0
                && !SwarmPathBudgetRegistry.reserve(level, mob, requiredPathQueries)) {
            // Unknown evidence is neither a valid path nor a failed path.
            // Returning null means "deferred", not "use direct route".
            mob.getData(SwarmAttachments.AGENT_STATE.get()).clearPlannerTelemetry();
            return null;
        }
        if (requiredPathQueries == 0) {
            SwarmPathBudgetRegistry.cancel(level, mob);
        }
        // No open candidate can be chosen if the entire detour is blocked.
        // Avoid an additional entity-index scan in that common wall case.
        List<Vec2> congestionPeers = !hasUnblockedCandidate
                ? List.of()
                : findCongestionPeers(level, self, candidatePoints);
        double congestionRadius = SwarmConfig.NAV_LOCAL_CONGESTION_RADIUS.get();
        List<SwarmLocalPlannerPolicy.Candidate> candidates = new ArrayList<>();
        int blockedCount = 0;
        int unreachableCount = 0;
        int pathQueries = 0;

        for (int i = 0; i < OBSTACLE_LATERAL_SCALES.length; i++) {
            double lateralOffset = lateralDistance * OBSTACLE_LATERAL_SCALES[i];
            Vec2 candidate = candidatePoints.get(i);
            boolean blocked = blockedCandidates[i];
            if (blocked) blockedCount++;
            double congestion = SwarmCongestionPolicy.countWithin(congestionPeers, candidate, congestionRadius);

            boolean pathReachable = true;
            int pathNodeCount = 0;
            double pathResidualDistance = 0.0;

            if (!blocked && SwarmConfig.NAV_PATH_EVIDENCE_ENABLED.get()) {
                pathQueries++;
                var path = mob.getNavigation().createPath(
                        BlockPos.containing(candidate.x(), mob.getY(), candidate.z()),
                        0
                );

                if (path != null) {
                    pathNodeCount = path.getNodeCount();
                    pathResidualDistance = path.getDistToTarget();
                } else {
                    pathResidualDistance = Double.POSITIVE_INFINITY;
                }
                pathReachable = SwarmPathEvidencePolicy.acceptable(
                        path != null,
                        path != null && path.canReach(),
                        pathResidualDistance,
                        SwarmConfig.NAV_PATH_MAX_RESIDUAL_DISTANCE.get()
                );
                BlockPos evidencePosition = BlockPos.containing(
                        candidate.x(), mob.getY(), candidate.z());
                if (!pathReachable) {
                    SwarmRouteFailureRegistry.reportFailure(level,
                            SwarmAgentProfiles.profile(mob).archetype(),
                            SwarmRouteFailureCause.PATH_EVIDENCE_REJECTED,
                            evidencePosition, gameTick);
                    unreachableCount++;
                }
            }

            candidates.add(new SwarmLocalPlannerPolicy.Candidate(
                    candidate,
                    blocked,
                    lateralOffset,
                    congestion,
                    pathReachable,
                    pathNodeCount,
                    pathResidualDistance
            ));
        }

        SwarmLocalPlannerPolicy.Choice choice = SwarmLocalPlannerPolicy.choose(
                self,
                destination,
                candidates,
                SwarmConfig.NAV_LOCAL_PROGRESS_WEIGHT.get(),
                SwarmConfig.NAV_LOCAL_LATERAL_PENALTY.get(),
                SwarmConfig.NAV_LOCAL_CONGESTION_PENALTY.get()
                        * speciesProfile.congestionPenaltyScale()
                        * SwarmAgentProfiles.zombieVariant(mob).congestionPenaltyMultiplier(),
                SwarmConfig.NAV_PATH_NODE_PENALTY.get(),
                SwarmConfig.NAV_PATH_RESIDUAL_PENALTY.get()
        );

        boolean verticalFallbackActive = false;
        int verticalCandidatesEvaluated = 0;
        int verticalSelectedIndex = -1;
        double verticalFallbackY = Double.NaN;
        double verticalFallbackScore = Double.POSITIVE_INFINITY;

        if (!choice.active() && SwarmConfig.NAV_PATH_EVIDENCE_ENABLED.get()) {
            for (int i = 0; i < verticalCandidates.size(); i++) {
                VerticalRouteCandidate candidate = verticalCandidates.get(i);
                if (!SwarmPathBudgetRegistry.reserve(level, mob, 1)) {
                    // Preserve the partial evidence, but defer the whole route
                    // episode rather than treating an unqueried point as failed.
                    int partialCandidateCount = candidates.size() + verticalCandidatesEvaluated;
                    mob.getData(SwarmAttachments.AGENT_STATE.get()).updatePlannerTelemetry(
                            SwarmPlannerContext.OBSTACLE_DETOUR,
                            partialCandidateCount,
                            blockedCount,
                            unreachableCount,
                            Math.max(0, partialCandidateCount - blockedCount - unreachableCount),
                            choice.candidateIndex(),
                            choice.score(),
                            pathQueries
                    );
                    return null;
                }

                verticalCandidatesEvaluated++;
                pathQueries++;
                var verticalPath = mob.getNavigation().createPath(candidate.position(), 0);
                int verticalNodeCount = verticalPath == null ? 0 : verticalPath.getNodeCount();
                double verticalResidual = verticalPath == null
                        ? Double.POSITIVE_INFINITY
                        : verticalPath.getDistToTarget();
                boolean reachable = SwarmPathEvidencePolicy.acceptable(
                        verticalPath != null,
                        verticalPath != null && verticalPath.canReach(),
                        verticalResidual,
                        SwarmConfig.NAV_PATH_MAX_RESIDUAL_DISTANCE.get()
                );
                double score = Math.abs(candidate.y() - mob.getY()) * 2.0
                        + verticalNodeCount * SwarmConfig.NAV_PATH_NODE_PENALTY.get()
                        + verticalResidual * SwarmConfig.NAV_PATH_RESIDUAL_PENALTY.get();

                if (reachable) {
                    verticalFallbackActive = true;
                    verticalSelectedIndex = i;
                    verticalFallbackY = candidate.y();
                    verticalFallbackScore = score;
                    SwarmRouteFailureRegistry.reportPathEvidenceAccepted(level,
                            SwarmAgentProfiles.profile(mob).archetype(), candidate.position());
                    break;
                }

                SwarmRouteFailureRegistry.reportFailure(
                        level, SwarmAgentProfiles.profile(mob).archetype(),
                        SwarmRouteFailureCause.PATH_EVIDENCE_REJECTED,
                        candidate.position(), gameTick);
                unreachableCount++;
            }
        }

        int reportedCandidates = candidates.size() + verticalCandidatesEvaluated;
        int selectedCandidate = verticalFallbackActive
                ? candidates.size() + verticalSelectedIndex
                : choice.candidateIndex();
        double selectedScore = verticalFallbackActive
                ? verticalFallbackScore
                : choice.score();
        mob.getData(SwarmAttachments.AGENT_STATE.get()).updatePlannerTelemetry(
                SwarmPlannerContext.OBSTACLE_DETOUR,
                reportedCandidates,
                blockedCount,
                unreachableCount,
                Math.max(0, reportedCandidates - blockedCount - unreachableCount),
                selectedCandidate,
                selectedScore,
                pathQueries
        );

        if (SwarmVerticalRoutePolicy.preferVerticalFallback(
                choice.active(), verticalFallbackActive)) {
            return new SwarmObstacleAvoidancePolicy.Avoidance(
                    new Vec2(frontProbe.x(), frontProbe.z()),
                    true,
                    0,
                    verticalFallbackY
            );
        }

        if (!choice.active()) {
            return new SwarmObstacleAvoidancePolicy.Avoidance(destination, false, 0);
        }

        Vec2 lateralDelta = choice.waypoint().subtract(frontProbe);
        double lateralProjection = lateralDelta.x() * left.x() + lateralDelta.z() * left.z();
        int side = lateralProjection >= 0.0 ? 1 : -1;
        return new SwarmObstacleAvoidancePolicy.Avoidance(choice.waypoint(), true, side);
    }

    /**
     * One conservative entity-index scan covers every candidate in this local
     * planning episode. Capturing positions also guarantees each candidate is
     * scored against the same peer snapshot, preventing intra-plan jitter.
     */
    private List<Vec2> findCongestionPeers(
            ServerLevel level,
            Vec2 self,
            List<Vec2> candidatePoints
    ) {
        if (candidatePoints.isEmpty()) {
            return List.of();
        }
        double radius = SwarmCongestionPolicy.scanRadius(
                self, candidatePoints, SwarmConfig.NAV_LOCAL_CONGESTION_RADIUS.get()
        );
        return level.getEntitiesOfClass(
                        PathfinderMob.class,
                        mob.getBoundingBox().inflate(radius),
                        peer -> peer != mob
                                && peer.isAlive()
                                && SwarmAgentProfiles.isSupported(peer)
                ).stream()
                .map(peer -> new Vec2(peer.getX(), peer.getZ()))
                .toList();
    }

    private boolean canUseSpiderClimbLane(ServerLevel level,
            double x, double z, double targetY) {
        if (!(mob instanceof Spider)
                || !(mob.getNavigation() instanceof WallClimberNavigation)
                || !SwarmConfig.SPIDER_TERRAIN_ADAPTATION_ENABLED.get()
                || !Double.isFinite(targetY)
                || targetY < mob.getY() - 0.5) {
            return false;
        }

        BlockPos base = BlockPos.containing(x, mob.getY(), z);
        if (!level.isInWorldBounds(base) || !level.hasChunkAt(base)) return false;

        int wallHeight = 0;
        for (int offset = 0;
                offset <= SwarmSpiderTerrainPolicy.MAX_CLIMB_WALL_HEIGHT;
                offset++) {
            BlockPos wallPos = base.above(offset);
            if (!level.isInWorldBounds(wallPos) || !level.hasChunkAt(wallPos)) {
                return false;
            }
            if (level.getBlockState(wallPos)
                    .getCollisionShape(level, wallPos).isEmpty()) {
                break;
            }
            wallHeight++;
        }

        int landingY = base.getY() + wallHeight;
        boolean headroomClear = wallHeight >= SwarmSpiderTerrainPolicy.MIN_CLIMB_WALL_HEIGHT
                && wallHeight <= SwarmSpiderTerrainPolicy.MAX_CLIMB_WALL_HEIGHT;
        for (int offset = 0; headroomClear && offset < 2; offset++) {
            BlockPos clearance = new BlockPos(base.getX(), landingY + offset, base.getZ());
            headroomClear = level.isInWorldBounds(clearance)
                    && level.hasChunkAt(clearance)
                    && level.getBlockState(clearance)
                            .getCollisionShape(level, clearance).isEmpty()
                    && level.getFluidState(clearance).isEmpty();
        }

        return SwarmSpiderTerrainPolicy.preferNativeClimb(
                true, true, true, wallHeight, headroomClear, targetY - mob.getY());
    }

    private boolean isProbeBlocked(ServerLevel level, double x, double z) {
        return isProbeBlockedAtY(level, x, mob.getY(), z);
    }

    private boolean isProbeBlockedAtY(
            ServerLevel level,
            double x,
            double feetY,
            double z
    ) {
        if (!Double.isFinite(feetY)) return true;

        int minY = (int) Math.floor(feetY);
        int maxY = Math.max(minY,
                (int) Math.floor(feetY + mob.getBbHeight() - 0.01));

        for (int y = minY; y <= maxY; y++) {
            BlockPos pos = BlockPos.containing(x, y, z);
            if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) {
                return true;
            }
            if (!level.getBlockState(pos)
                    .getCollisionShape(level, pos).isEmpty()) {
                return true;
            }
        }

        if (!SwarmConfig.NAV_WALKABILITY_ENABLED.get()) {
            return false;
        }

        BlockPos footPos = BlockPos.containing(x, minY, z);
        if (!level.isInWorldBounds(footPos) || !level.hasChunkAt(footPos)) {
            return true;
        }
        if (level.getFluidState(footPos).is(FluidTags.WATER)) {
            return false;
        }

        int maxDrop = SwarmConfig.NAV_MAX_PROBE_DROP_BLOCKS.get();
        for (int depth = 0; depth <= maxDrop; depth++) {
            BlockPos supportPos = BlockPos.containing(x, minY - 1 - depth, z);
            if (!level.isInWorldBounds(supportPos) || !level.hasChunkAt(supportPos)) {
                return true;
            }
            boolean supported =
                    !level.getBlockState(supportPos)
                            .getCollisionShape(level, supportPos).isEmpty()
                            || level.getFluidState(supportPos).is(FluidTags.WATER);
            if (supported) return false;
        }

        return true;
    }

    private SwarmNavigationRecoveryPolicy.Recovery chooseRecoveryWaypoint(
            ServerLevel level,
            Vec2 self,
            Vec2 destination
    ) {
        var speciesProfile = SwarmSpeciesNavigationPolicy.profile(SwarmAgentProfiles.profile(mob).archetype());
        List<SwarmRecoveryCandidatePolicy.RecoveryCandidate> generated =
                SwarmRecoveryCandidatePolicy.generate(
                        self,
                        destination,
                        SwarmConfig.NAV_RECOVERY_LATERAL_DISTANCE.get()
                                * speciesProfile.recoveryLateralScale()
                );
        long gameTick = level.getGameTime();

        if (generated.isEmpty()) {
            SwarmPathBudgetRegistry.cancel(level, mob);
            return new SwarmNavigationRecoveryPolicy.Recovery(destination, false);
        }

        List<Vec2> candidatePoints = generated.stream()
                .map(SwarmRecoveryCandidatePolicy.RecoveryCandidate::waypoint)
                .toList();
        boolean[] blockedCandidates = new boolean[generated.size()];
        for (int i = 0; i < candidatePoints.size(); i++) {
            Vec2 point = candidatePoints.get(i);
            blockedCandidates[i] = isProbeBlocked(level, point.x(), point.z())
                    || SwarmRouteFailureRegistry.shouldAvoid(level,
                            SwarmAgentProfiles.profile(mob).archetype(),
                            BlockPos.containing(point.x(), mob.getY(), point.z()),
                            gameTick, speciesProfile.repeatedFailureThreshold(),
                            speciesProfile.failureMemoryTicks());
        }
        int requiredPathQueries = SwarmPathProbePolicy.requiredQueries(
                blockedCandidates, SwarmConfig.NAV_PATH_EVIDENCE_ENABLED.get()
        );
        if (requiredPathQueries > 0
                && !SwarmPathBudgetRegistry.reserve(level, mob, requiredPathQueries)) {
            // null means deferred, not a recovery failure or evidence verdict.
            mob.getData(SwarmAttachments.AGENT_STATE.get()).clearPlannerTelemetry();
            return null;
        }
        List<Vec2> congestionPeers = SwarmPathProbePolicy.requiredQueries(blockedCandidates, true) == 0
                ? List.of()
                : findCongestionPeers(level, self, candidatePoints);
        double congestionRadius = SwarmConfig.NAV_LOCAL_CONGESTION_RADIUS.get();
        List<SwarmLocalPlannerPolicy.Candidate> candidates = new ArrayList<>();
        int blockedCount = 0;
        int unreachableCount = 0;
        int pathQueries = 0;
        for (int i = 0; i < generated.size(); i++) {
            var recoveryCandidate = generated.get(i);
            Vec2 candidate = candidatePoints.get(i);
            boolean blocked = blockedCandidates[i];
            if (blocked) blockedCount++;
            double congestion = SwarmCongestionPolicy.countWithin(congestionPeers, candidate, congestionRadius);

            boolean pathReachable = true;
            int pathNodeCount = 0;
            double pathResidualDistance = 0.0;

            if (!blocked && SwarmConfig.NAV_PATH_EVIDENCE_ENABLED.get()) {
                pathQueries++;
                var path = mob.getNavigation().createPath(
                        BlockPos.containing(candidate.x(), mob.getY(), candidate.z()),
                        0
                );
                if (path != null) {
                    pathNodeCount = path.getNodeCount();
                    pathResidualDistance = path.getDistToTarget();
                } else {
                    pathResidualDistance = Double.POSITIVE_INFINITY;
                }
                pathReachable = SwarmPathEvidencePolicy.acceptable(
                        path != null,
                        path != null && path.canReach(),
                        pathResidualDistance,
                        SwarmConfig.NAV_PATH_MAX_RESIDUAL_DISTANCE.get()
                );
                BlockPos evidencePosition = BlockPos.containing(
                        candidate.x(), mob.getY(), candidate.z());
                if (!pathReachable) {
                    SwarmRouteFailureRegistry.reportFailure(level,
                            SwarmAgentProfiles.profile(mob).archetype(),
                            SwarmRouteFailureCause.PATH_EVIDENCE_REJECTED,
                            evidencePosition, gameTick);
                    unreachableCount++;
                }
            }

            candidates.add(new SwarmLocalPlannerPolicy.Candidate(
                    candidate,
                    blocked,
                    recoveryCandidate.lateralOffset(),
                    congestion,
                    pathReachable,
                    pathNodeCount,
                    pathResidualDistance
            ));
        }

        SwarmLocalPlannerPolicy.Choice choice = SwarmLocalPlannerPolicy.choose(
                self,
                destination,
                candidates,
                SwarmConfig.NAV_LOCAL_PROGRESS_WEIGHT.get(),
                SwarmConfig.NAV_LOCAL_LATERAL_PENALTY.get(),
                SwarmConfig.NAV_LOCAL_CONGESTION_PENALTY.get()
                        * speciesProfile.congestionPenaltyScale()
                        * SwarmAgentProfiles.zombieVariant(mob).congestionPenaltyMultiplier(),
                SwarmConfig.NAV_PATH_NODE_PENALTY.get(),
                SwarmConfig.NAV_PATH_RESIDUAL_PENALTY.get()
        );

        mob.getData(SwarmAttachments.AGENT_STATE.get()).updatePlannerTelemetry(
                SwarmPlannerContext.RECOVERY,
                candidates.size(),
                blockedCount,
                unreachableCount,
                Math.max(0, candidates.size() - blockedCount - unreachableCount),
                choice.candidateIndex(),
                choice.score(),
                pathQueries
        );

        if (!choice.active()) {
            return new SwarmNavigationRecoveryPolicy.Recovery(destination, false);
        }

        return new SwarmNavigationRecoveryPolicy.Recovery(choice.waypoint(), true);
    }

    private void updateRecoveryState() {
        if (!(mob.level() instanceof ServerLevel level)) {
            return;
        }

        long gameTick = level.getGameTime();
        SwarmAgentState state = mob.getData(SwarmAttachments.AGENT_STATE.get());
        if (SwarmNavigationEpisodePolicy.abandonStaleRecovery(
                recoveryActive, state.directObservation(),
                state.behaviorMode(), recoveryPlanAnchorX, recoveryPlanAnchorZ,
                state.destinationX(), state.destinationZ())) {
            clearObsoleteNavigation(state);
            state.recordNavigationEpisodeReset();
            return;
        }
        if (recoveryActive) {
            if (gameTick >= recoveryUntilTick) {
                recoveryActive = false;
                resetProgressSample();
            }
            return;
        }

        if (progressSampleTick == Long.MIN_VALUE) {
            resetProgressSample();
            return;
        }

        long elapsed = gameTick - progressSampleTick;
        if (elapsed < SwarmConfig.NAV_STUCK_WINDOW_TICKS.get()) {
            return;
        }

        double moved = Math.hypot(
                mob.getX() - progressSampleX,
                mob.getZ() - progressSampleZ
        );
        // A rejected or never-issued native command is not physical stall evidence.
        if (!commandIssued || !state.hasDestination()) {
            resetProgressSample();
            return;
        }

        // Spider climbing is real movement even with unchanged X/Z.
        // Only credit vertical motion toward the accepted command height.
        if (mob instanceof Spider && Double.isFinite(progressSampleCommandY)
                && Math.abs(lastCommandY - progressSampleCommandY) <= 0.5
                && Math.abs(progressSampleCommandY - progressSampleY)
                    - Math.abs(progressSampleCommandY - mob.getY())
                    >= SwarmConfig.NAV_STUCK_MIN_PROGRESS.get()) {
            resetProgressSample();
            return;
        }

        double remaining = Math.hypot(
                state.destinationX() - mob.getX(),
                state.destinationZ() - mob.getZ()
        );

        // A mob can slide or oscillate along an obstacle while still
        // changing position. Compare progress toward the same sampled
        // destination as well as displacement; a completed partial path
        // with no net approach is a real stall.
        double destinationShift = progressSampleHasDestination
                ? Math.hypot(state.destinationX() - progressSampleDestinationX,
                        state.destinationZ() - progressSampleDestinationZ)
                : Double.POSITIVE_INFINITY;
        if (destinationShift > 1.5 || !progressSampleHasDestination) {
            resetProgressSample();
            return;
        }
        double sampleRemaining = Math.hypot(
                progressSampleDestinationX - progressSampleX,
                progressSampleDestinationZ - progressSampleZ);
        double progressTowardDestination = sampleRemaining - Math.hypot(
                progressSampleDestinationX - mob.getX(),
                progressSampleDestinationZ - mob.getZ());
        boolean stalled = SwarmNavigationProgressPolicy.isStalled(
                moved,
                progressTowardDestination,
                mob.getNavigation().isDone(),
                remaining,
                SwarmConfig.NAV_STUCK_MIN_PROGRESS.get(),
                Math.max(1.5, SwarmConfig.NAV_STUCK_MIN_PROGRESS.get() * 2.0));
        if (stalled) {
            // A native path can be accepted even when it is only a partial
            // path. Physical no-progress over the full stuck window is a
            // separate, real failure signal from moveTo rejection.
            BlockPos stalledCell = BlockPos.containing(
                    state.destinationX(), mob.getY(), state.destinationZ());
            SwarmRouteFailureRegistry.reportFailure(level,
                    SwarmAgentProfiles.profile(mob).archetype(),
                    SwarmRouteFailureCause.NAVIGATION_STALLED,
                    stalledCell, gameTick);
            state.recordNavigationPathFailure(gameTick, state.role());

            var recovery = chooseRecoveryWaypoint(
                    level,
                    new Vec2(mob.getX(), mob.getZ()),
                    new Vec2(state.destinationX(), state.destinationZ())
            );
            if (recovery == null) {
                // The stall itself is real even when the recovery probe is
                // budget-deferred. Start a fresh sample instead of counting
                // the same stationary interval again on every tick.
                resetProgressSample();
                return;
            }
            state.recordRecoveryPlanning(recovery.active());

            if (recovery.active()) {
                obstacleDetourActive = false;
                obstacleDetourY = Double.NaN;
                obstacleDetourUntilTick = Long.MIN_VALUE;
                recoveryActive = true;
                recoveryPlanAnchorX = state.destinationX();
                recoveryPlanAnchorZ = state.destinationZ();
                recoveryX = recovery.waypoint().x();
                recoveryZ = recovery.waypoint().z();
                state.updateNavigationTelemetry(
                        SwarmNavigationMode.RECOVERY,
                        recoveryX,
                        recoveryZ,
                        true
                );
                recoveryUntilTick = gameTick + SwarmConfig.NAV_RECOVERY_DURATION_TICKS.get();
                mob.getNavigation().stop();
            }
        }

        resetProgressSample();
    }

    private void observeWaypointExecution(SwarmAgentState state) {
        if (!state.waypointExecution().observe(mob.getX(), mob.getY(), mob.getZ())) return;
        // Only physical arrival proves that a partial path actually made progress.
        state.clearNavigationFailureStreak();
        if (mob.level() instanceof ServerLevel level) {
            var execution = state.waypointExecution();
            SwarmRouteFailureRegistry.reportSuccess(level,
                    SwarmAgentProfiles.profile(mob).archetype(),
                    BlockPos.containing(execution.waypointX(),
                            execution.waypointY(), execution.waypointZ()));
        }
    }

    private void resetProgressSample() {
        progressSampleX = mob.getX();
        progressSampleY = mob.getY();
        progressSampleCommandY = commandIssued ? lastCommandY : Double.NaN;
        progressSampleZ = mob.getZ();
        SwarmAgentState state = mob.getData(SwarmAttachments.AGENT_STATE.get());
        progressSampleHasDestination = state.hasDestination();
        if (progressSampleHasDestination) {
            progressSampleDestinationX = state.destinationX();
            progressSampleDestinationZ = state.destinationZ();
        } else {
            progressSampleDestinationX = Double.NaN;
            progressSampleDestinationZ = Double.NaN;
        }
        if (mob.level() instanceof ServerLevel level) {
            progressSampleTick = level.getGameTime();
        } else {
            progressSampleTick = Long.MIN_VALUE;
        }
    }

    private static boolean validTarget(Player player) {
        return player.isAlive() && !player.isSpectator() && !player.isCreative();
    }
}
