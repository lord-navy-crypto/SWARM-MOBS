package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmAgentArchetype;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Capability-aware wrapper around the deterministic local slot allocator.
 *
 * Agents share perception, communication, cohesion, separation and alignment across
 * species, but tactical slots are allocated only among peers with the same capability
 * archetype. Adding a ranged-support agent therefore does not reshuffle assault roles.
 */
public final class CapabilitySlotAllocator {

    public record Member(UUID id, SwarmAgentArchetype archetype) {}

    public static int allocate(
            UUID self,
            SwarmAgentArchetype selfArchetype,
            List<Member> localMembers,
            int formationSlots
    ) {
        int slots = Math.max(1, formationSlots);
        if (self == null || localMembers == null || localMembers.isEmpty()) {
            return 0;
        }

        // The local roster is small and capped. De-duplicate IDs in one pass,
        // then count the UUIDs preceding self instead of allocating and sorting
        // a second list on every agent's planning sample.
        Set<UUID> sameCapability = new HashSet<>();
        for (Member member : localMembers) {
            if (member != null && member.id() != null
                    && member.archetype() == selfArchetype) {
                sameCapability.add(member.id());
            }
        }

        int rank = 0;
        for (UUID id : sameCapability) {
            if (id.compareTo(self) < 0) rank++;
        }
        return Math.floorMod(rank, slots);
    }

    private CapabilitySlotAllocator() {}
}
