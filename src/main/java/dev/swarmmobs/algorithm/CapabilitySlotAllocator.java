package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmAgentArchetype;

import java.util.List;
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

        // The local roster is already capped. Count unique same-capability
        // UUIDs preceding self with a bounded scan, avoiding one HashSet
        // allocation for every mob on every planning sample.
        int rank = 0;
        for (int i = 0; i < localMembers.size(); i++) {
            Member member = localMembers.get(i);
            if (member == null || member.id() == null
                    || member.id().equals(self)
                    || member.archetype() != selfArchetype
                    || member.id().compareTo(self) >= 0) continue;
            boolean duplicate = false;
            for (int prior = 0; prior < i; prior++) {
                Member earlier = localMembers.get(prior);
                if (earlier != null && member.id().equals(earlier.id())
                        && earlier.archetype() == selfArchetype) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) rank++;
        }
        return Math.floorMod(rank, slots);
    }

    private CapabilitySlotAllocator() {}
}
