package dev.swarmmobs.playerhunter;

import org.junit.jupiter.api.Test;
import dev.swarmmobs.algorithm.SwarmExperienceMemory;
import dev.swarmmobs.algorithm.SwarmPerformanceGovernorPolicy;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Maneuver;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class HunterEncounterPolicyTest {
    private static UUID id(long value) {
        return new UUID(0, value);
    }

    @Test
    void deterministicAuctionAssignsLeaderRangedAndFlanker() {
        var members = List.of(
                new HunterEncounterPolicy.Member(id(4), true, true, 0.9),
                new HunterEncounterPolicy.Member(id(1), false, true, 0.95),
                new HunterEncounterPolicy.Member(id(2), true, false, 0.8),
                new HunterEncounterPolicy.Member(id(3), false, true, 0.85));

        var assignments = HunterEncounterPolicy.assign(members);
        assertEquals(HunterEncounterPolicy.Role.LEADER, role(assignments, id(1)));
        assertEquals(HunterEncounterPolicy.Role.RANGED, role(assignments, id(2)));
        assertEquals(HunterEncounterPolicy.Role.FLANKER, role(assignments, id(3)));
        assertEquals(HunterEncounterPolicy.Role.COMPANION, role(assignments, id(4)));
    }

    @Test
    void lowHealthMemberIsReservedForRecovery() {
        var assignments = HunterEncounterPolicy.assign(List.of(
                new HunterEncounterPolicy.Member(id(1), false, true, 0.9),
                new HunterEncounterPolicy.Member(id(2), false, true, 0.2)));
        assertEquals(HunterEncounterPolicy.Role.RECOVER, role(assignments, id(2)));
    }

    @Test
    void identicalCandidateSetProducesIdenticalAssignments() {
        var members = List.of(
                new HunterEncounterPolicy.Member(id(5), true, true, 0.7),
                new HunterEncounterPolicy.Member(id(2), false, true, 0.8),
                new HunterEncounterPolicy.Member(id(3), true, false, 0.9));
        assertEquals(HunterEncounterPolicy.assign(members),
                HunterEncounterPolicy.assign(List.of(members.get(2), members.get(0), members.get(1))));
    }

    @Test
    void emptyOrInvalidCandidateSetIsSafe() {
        assertTrue(HunterEncounterPolicy.assign(List.of()).isEmpty());
        assertTrue(HunterEncounterPolicy.assign(java.util.Arrays.asList(
                null, new HunterEncounterPolicy.Member(null, true, true, 1.0))).isEmpty());
    }

    @Test
    void localCapabilitySampleRemainsBoundedAndDeterministicAtLargerCrowdSizes() {
        for (int count : new int[]{10, 25, 50, 100}) {
            var crowd = new java.util.ArrayList<UUID>();
            for (int i = 1; i <= count; i++) crowd.add(id(i));
            UUID self = id(count);
            var first = HunterEncounterPolicy.sampleLocalPeers(crowd, self, u -> u);
            java.util.Collections.reverse(crowd);
            var reverse = HunterEncounterPolicy.sampleLocalPeers(crowd, self, u -> u);
            assertEquals(Math.min(count, HunterEncounterPolicy.MAX_MEMBERS), first.size());
            assertTrue(first.contains(self));
            assertEquals(first, reverse);
        }
    }

    @Test
    void woundedButCombatCapableMemberCanLeadWhenFirstMemberIsRecovering() {
        var assigned = HunterEncounterPolicy.assign(List.of(
                new HunterEncounterPolicy.Member(id(1), false, true, 0.10),
                new HunterEncounterPolicy.Member(id(2), false, true, 0.35)));
        assertEquals(HunterEncounterPolicy.Role.RECOVER, role(assigned, id(1)));
        assertEquals(HunterEncounterPolicy.Role.LEADER, role(assigned, id(2)));
    }

    @Test
    void retreatOverridesStaleFlankingAssignment() {
        assertEquals(Maneuver.RETREAT, HunterEncounterPolicy.applyRole(
                Maneuver.RETREAT, HunterEncounterPolicy.Role.FLANKER, true, 0.29, 4, 5, false, true));
        assertEquals(Maneuver.PRESS, HunterEncounterPolicy.applyRole(
                Maneuver.FLANK, HunterEncounterPolicy.Role.RECOVER, true, 0.35, 4, 5, false, true));
    }

    @Test
    void optionalFlankRequiresDirectSightHealthRangeAndCooldown() {
        var flank = HunterEncounterPolicy.Role.FLANKER;
        assertEquals(Maneuver.FLANK, HunterEncounterPolicy.applyRole(Maneuver.PRESS, flank,
                true, 0.9, 3, 5, false, true));
        assertEquals(Maneuver.PRESS, HunterEncounterPolicy.applyRole(Maneuver.PRESS, flank,
                false, 0.9, 3, 5, false, true));
        assertEquals(Maneuver.PRESS, HunterEncounterPolicy.applyRole(Maneuver.PRESS, flank,
                true, 0.39, 3, 5, false, true));
        assertEquals(Maneuver.PRESS, HunterEncounterPolicy.applyRole(Maneuver.PRESS, flank,
                true, 0.9, 2, 5, false, true));
        assertEquals(Maneuver.PRESS, HunterEncounterPolicy.applyRole(Maneuver.PRESS, flank,
                true, 0.9, 3, 11, false, true));
        assertEquals(Maneuver.PRESS, HunterEncounterPolicy.applyRole(Maneuver.PRESS, flank,
                true, 0.9, 3, 5, true, true));
        assertEquals(Maneuver.PRESS, HunterEncounterPolicy.applyRole(Maneuver.PRESS, flank,
                true, 0.9, 3, 5, false, false));
    }

    @Test
    void optionalFlankLearningNeedsConfidenceAndRespectsCriticalMode() {
        var normal = SwarmPerformanceGovernorPolicy.Mode.NORMAL;
        var critical = SwarmPerformanceGovernorPolicy.Mode.CRITICAL;
        var memory = new SwarmExperienceMemory(4, 120, 0.2);
        assertEquals(60, HunterEncounterPolicy.flankCooldown(null, normal));
        memory.recordVerifiedOutcome(1, false, 10);
        assertEquals(60, HunterEncounterPolicy.flankCooldown(memory.estimate(1, 10), normal));
        for (int i = 0; i < 7; i++) memory.recordVerifiedOutcome(1, false, 11 + i);
        assertEquals(120, HunterEncounterPolicy.flankCooldown(memory.estimate(1, 18), normal));
        assertEquals(60, HunterEncounterPolicy.flankCooldown(memory.estimate(1, 200), normal));
        assertEquals(120, HunterEncounterPolicy.flankCooldown(null, critical));
    }

    private static HunterEncounterPolicy.Role role(
            List<HunterEncounterPolicy.Assignment> assignments, UUID id) {
        return assignments.stream().filter(a -> a.id().equals(id))
                .findFirst().orElseThrow().role();
    }
}
