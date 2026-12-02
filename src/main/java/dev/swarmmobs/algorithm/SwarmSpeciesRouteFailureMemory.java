package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmAgentArchetype;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Short-lived shared route evidence partitioned by locomotion archetype.
 * Members of the same archetype learn from one another, while other species
 * and different failure sources cannot combine evidence against a viable path.
 */
public final class SwarmSpeciesRouteFailureMemory {
    public static final int MAX_TOTAL_ENTRIES =
            SwarmRouteFailureMemory.MAX_ENTRIES * SwarmAgentArchetype.values().length;

    private final Map<SwarmAgentArchetype, SwarmRouteFailureMemory> memories =
            new EnumMap<>(SwarmAgentArchetype.class);

    public void reportFailure(SwarmAgentArchetype archetype, SwarmRouteFailureCause cause,
            long positionKey, long now) {
        memory(archetype).reportFailure(cause, positionKey, now);
    }

    public boolean shouldAvoid(SwarmAgentArchetype archetype, long positionKey,
            long now, int threshold, long memoryTicks) {
        SwarmRouteFailureMemory memory = memories.get(requireArchetype(archetype));
        return memory != null && memory.shouldAvoid(positionKey, now, threshold, memoryTicks);
    }

    public boolean shouldAvoid(SwarmAgentArchetype archetype, SwarmRouteFailureCause cause,
            long positionKey, long now, int threshold, long memoryTicks) {
        SwarmRouteFailureMemory memory = memories.get(requireArchetype(archetype));
        return memory != null && memory.shouldAvoid(cause, positionKey, now, threshold, memoryTicks);
    }

    public void reportCommandAccepted(SwarmAgentArchetype archetype, long positionKey) {
        SwarmRouteFailureMemory memory = memories.get(requireArchetype(archetype));
        if (memory != null) memory.reportCommandAccepted(positionKey);
    }

    public void reportPathEvidenceAccepted(SwarmAgentArchetype archetype, long positionKey) {
        SwarmRouteFailureMemory memory = memories.get(requireArchetype(archetype));
        if (memory != null) memory.reportPathEvidenceAccepted(positionKey);
    }

    public void reportSuccess(SwarmAgentArchetype archetype, long positionKey) {
        SwarmRouteFailureMemory memory = memories.get(requireArchetype(archetype));
        if (memory != null) memory.reportSuccess(positionKey);
    }

    public int failureCount(SwarmAgentArchetype archetype, long positionKey, long now) {
        SwarmRouteFailureMemory memory = memories.get(requireArchetype(archetype));
        return memory == null ? 0 : memory.failureCount(positionKey, now);
    }

    public int failureCount(SwarmAgentArchetype archetype, SwarmRouteFailureCause cause,
            long positionKey, long now) {
        SwarmRouteFailureMemory memory = memories.get(requireArchetype(archetype));
        return memory == null ? 0 : memory.failureCount(cause, positionKey, now);
    }

    public int size(SwarmAgentArchetype archetype, long now) {
        SwarmRouteFailureMemory memory = memories.get(requireArchetype(archetype));
        return memory == null ? 0 : memory.size(now);
    }

    public int size(long now) {
        int total = 0;
        for (SwarmRouteFailureMemory memory : memories.values()) total += memory.size(now);
        return total;
    }

    private SwarmRouteFailureMemory memory(SwarmAgentArchetype archetype) {
        return memories.computeIfAbsent(requireArchetype(archetype),
                ignored -> new SwarmRouteFailureMemory());
    }

    private static SwarmAgentArchetype requireArchetype(SwarmAgentArchetype archetype) {
        return Objects.requireNonNull(archetype, "route failure archetype");
    }
}
