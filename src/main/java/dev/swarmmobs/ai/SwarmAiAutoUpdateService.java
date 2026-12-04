package dev.swarmmobs.ai;

import dev.swarmmobs.agent.SwarmAgentProfiles;
import dev.swarmmobs.config.SwarmConfig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Low-frequency server-tick scheduler for optional active Ollama updates.
 *
 * The hot path performs only config, tick, and single-flight checks. Entity
 * queries happen no more often than the configured interval and are limited
 * to player-adjacent regions. Inference remains asynchronous.
 *
 * Eligible dimensions are visited round-robin so an active Overworld swarm
 * cannot permanently starve Nether or End swarms of their own strategy refresh.
 */
public final class SwarmAiAutoUpdateService {
    private static final double ELIGIBLE_SWARM_RADIUS = 64.0;

    private static MinecraftServer scheduledServer;
    private static long nextRequestTick = Long.MIN_VALUE;
    private static String lastSelectedDimension;

    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (scheduledServer != server) {
            scheduledServer = server;
            nextRequestTick = Long.MIN_VALUE;
            lastSelectedDimension = null;
        }

        boolean configured = SwarmAiAutoUpdatePolicy.isConfigured(
                SwarmConfig.ENABLED.get(),
                SwarmConfig.EXTERNAL_AI_ENABLED.get(),
                SwarmConfig.EXTERNAL_AI_ACTIVE_ENABLED.get(),
                SwarmConfig.EXTERNAL_AI_AUTO_UPDATE_ENABLED.get()
        );
        if (!configured) {
            nextRequestTick = Long.MIN_VALUE;
            lastSelectedDimension = null;
            return;
        }

        if (!event.hasTime() || SwarmAiShadowService.requestInFlight()) {
            return;
        }

        long nowTick = server.overworld().getGameTime();
        if (!SwarmAiAutoUpdatePolicy.isDue(nowTick, nextRequestTick)) {
            return;
        }

        ServerLevel eligibleLevel = findNextEligibleLevel(server);
        if (eligibleLevel == null) {
            nextRequestTick = SwarmAiAutoUpdatePolicy.nextRequestTick(
                    nowTick, SwarmConfig.EXTERNAL_AI_AUTO_UPDATE_INTERVAL_TICKS.get()
            );
            return;
        }

        if (SwarmAiAutoUpdatePolicy.shouldRequest(
                SwarmConfig.ENABLED.get(),
                SwarmConfig.EXTERNAL_AI_ENABLED.get(),
                SwarmConfig.EXTERNAL_AI_ACTIVE_ENABLED.get(),
                SwarmConfig.EXTERNAL_AI_AUTO_UPDATE_ENABLED.get(),
                SwarmAiShadowService.requestInFlight(),
                event.hasTime(),
                true,
                nowTick,
                nextRequestTick
        )) {
            nextRequestTick = SwarmAiAutoUpdatePolicy.nextRequestTick(
                    nowTick, SwarmConfig.EXTERNAL_AI_AUTO_UPDATE_INTERVAL_TICKS.get()
            );
            SwarmAiShadowService.requestActive(eligibleLevel);
        }
    }

    public static void resetSchedule() {
        scheduledServer = null;
        nextRequestTick = Long.MIN_VALUE;
        lastSelectedDimension = null;
    }

    private static ServerLevel findNextEligibleLevel(MinecraftServer server) {
        List<ServerLevel> eligibleLevels = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            boolean eligible = false;
            for (Player player : level.players()) {
                AABB area = player.getBoundingBox().inflate(ELIGIBLE_SWARM_RADIUS);
                int localAgents = level.getEntitiesOfClass(
                        PathfinderMob.class,
                        area,
                        mob -> mob.isAlive() && SwarmAgentProfiles.isSupported(mob)
                ).size();
                if (localAgents >= 2) {
                    eligible = true;
                    break;
                }
            }
            if (eligible) {
                eligibleLevels.add(level);
            }
        }

        ServerLevel selected = SwarmDimensionRotationPolicy.next(
                eligibleLevels,
                lastSelectedDimension,
                level -> level.dimension().location().toString()
        );
        if (selected != null) {
            lastSelectedDimension = selected.dimension().location().toString();
        }
        return selected;
    }

    private SwarmAiAutoUpdateService() {}
}
