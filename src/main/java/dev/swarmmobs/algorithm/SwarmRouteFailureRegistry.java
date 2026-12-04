package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmAgentArchetype;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import java.util.Map;
import java.util.WeakHashMap;

/** Logical-server-thread registry; weak level keys cannot retain unloaded worlds. */
public final class SwarmRouteFailureRegistry {
    private static final Map<ServerLevel, SwarmSpeciesRouteFailureMemory> MEMORY =
            new WeakHashMap<>();

    public static void reportFailure(ServerLevel level, SwarmAgentArchetype archetype,
            SwarmRouteFailureCause cause, BlockPos position, long now) {
        memory(level).reportFailure(archetype, cause, position.asLong(), now);
    }

    public static void reportCommandAccepted(ServerLevel level,
            SwarmAgentArchetype archetype, BlockPos position) {
        memory(level).reportCommandAccepted(archetype, position.asLong());
    }

    public static void reportPathEvidenceAccepted(ServerLevel level,
            SwarmAgentArchetype archetype, BlockPos position) {
        memory(level).reportPathEvidenceAccepted(archetype, position.asLong());
    }

    public static int failureCount(ServerLevel level, SwarmAgentArchetype archetype,
            SwarmRouteFailureCause cause, BlockPos position, long now) {
        return memory(level).failureCount(archetype, cause, position.asLong(), now);
    }

    /** Call only after the entity physically reaches the accepted waypoint. */
    public static void reportSuccess(ServerLevel level, SwarmAgentArchetype archetype,
            BlockPos position) {
        memory(level).reportSuccess(archetype, position.asLong());
    }

    public static boolean shouldAvoid(ServerLevel level, SwarmAgentArchetype archetype,
            BlockPos position, long now, int threshold, long memoryTicks) {
        return memory(level).shouldAvoid(archetype, position.asLong(),
                now, threshold, memoryTicks);
    }

    /** Total active entries across all four locomotion archetypes and failure sources. */
    public static int size(ServerLevel level, long now) {
        return memory(level).size(now);
    }

    public static int size(ServerLevel level, SwarmAgentArchetype archetype, long now) {
        return memory(level).size(archetype, now);
    }

    private static SwarmSpeciesRouteFailureMemory memory(ServerLevel level) {
        return MEMORY.computeIfAbsent(level, unused -> new SwarmSpeciesRouteFailureMemory());
    }

    private SwarmRouteFailureRegistry() {}
}
