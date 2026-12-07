package dev.swarmmobs.playerhunter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Minecraft encounter role allocation; independent of world and navigation. */
public final class HunterEncounterPolicy {
    public enum Role { LEADER, COMPANION, RANGED, RECOVER }
    public record Member(UUID id, boolean ranged, boolean melee, double health) {}
    public record Assignment(UUID id, Role role) {}
    public static List<Assignment> assign(List<Member> members) {
        if (members.isEmpty()) return List.of();
        var sorted = new ArrayList<>(members);
        sorted.sort(Comparator.comparing(Member::id));
        // Stable ordering; prefer a healthy member able to use a melee item.
        Member leader = sorted.stream().filter(m -> m.health() >= 0.45 && m.melee())
                .findFirst().orElseGet(() -> sorted.stream().filter(m -> m.health() >= 0.45)
                        .findFirst().orElse(sorted.get(0)));
        var result = new ArrayList<Assignment>();
        boolean rangedAssigned = false;
        for (Member member : sorted) {
            Role role;
            if (member.id().equals(leader.id())) role = Role.LEADER;
            else if (member.health() < 0.30) role = Role.RECOVER;
            else if (member.ranged() && !rangedAssigned) { role = Role.RANGED; rangedAssigned = true; }
            else role = Role.COMPANION;
            result.add(new Assignment(member.id(), role));
        }
        return List.copyOf(result);
    }
    private HunterEncounterPolicy() {}
}
