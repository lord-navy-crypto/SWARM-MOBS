package dev.swarmmobs.playerhunter;

import org.junit.jupiter.api.Test;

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

    private static HunterEncounterPolicy.Role role(
            List<HunterEncounterPolicy.Assignment> assignments, UUID id) {
        return assignments.stream().filter(a -> a.id().equals(id))
                .findFirst().orElseThrow().role();
    }
}
