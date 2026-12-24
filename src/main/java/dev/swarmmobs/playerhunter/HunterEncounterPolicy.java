package dev.swarmmobs.playerhunter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Deterministic decentralized encounter-role auction.
 *
 * Every hunter evaluates the same bounded local candidate set and receives
 * the same result; UUID is the final tie-break. No single hunter owns the
 * encounter blackboard. The caller still enforces visibility, survival and
 * navigation constraints before executing a role.
 */
public final class HunterEncounterPolicy {
    public enum Role { LEADER, FLANKER, RANGED, COMPANION, RECOVER }
    public record Member(UUID id, boolean ranged, boolean melee, double health) {}
    public record Assignment(UUID id, Role role) {}

    public static List<Assignment> assign(List<Member> members) {
        if (members == null || members.isEmpty()) return List.of();
        var sorted = members.stream()
                .filter(m -> m != null && m.id() != null
                        && Double.isFinite(m.health()))
                .sorted(Comparator.comparing(Member::id))
                .toList();
        if (sorted.isEmpty()) return List.of();

        Member leader = sorted.stream().filter(m -> m.health() >= 0.45 && m.melee())
                .findFirst().orElseGet(() -> sorted.stream().filter(m -> m.health() >= 0.45)
                        .findFirst().orElse(sorted.get(0)));
        Member ranged = sorted.stream().filter(m -> !m.id().equals(leader.id())
                        && m.health() >= 0.30 && m.ranged())
                .findFirst().orElse(null);
        Member flanker = sorted.stream().filter(m -> !m.id().equals(leader.id())
                        && (ranged == null || !m.id().equals(ranged.id()))
                        && m.health() >= 0.40 && m.melee())
                .findFirst().orElse(null);

        var result = new ArrayList<Assignment>(sorted.size());
        for (Member member : sorted) {
            Role role;
            if (member.health() < 0.30) role = Role.RECOVER;
            else if (member.id().equals(leader.id())) role = Role.LEADER;
            else if (ranged != null && member.id().equals(ranged.id())) role = Role.RANGED;
            else if (flanker != null && member.id().equals(flanker.id())) role = Role.FLANKER;
            else role = Role.COMPANION;
            result.add(new Assignment(member.id(), role));
        }
        return List.copyOf(result);
    }

    private HunterEncounterPolicy() {}
}
