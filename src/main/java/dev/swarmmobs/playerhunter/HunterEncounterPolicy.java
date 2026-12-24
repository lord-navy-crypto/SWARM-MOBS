package dev.swarmmobs.playerhunter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.Function;
import java.util.UUID;
import dev.swarmmobs.algorithm.SwarmExperienceMemory;
import dev.swarmmobs.algorithm.SwarmPerformanceGovernorPolicy;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Maneuver;

/**
 * Deterministic decentralized encounter-role auction.
 *
 * Identical bounded local candidate sets produce identical results; UUID is
 * the final tie-break. Local views can differ. No global consensus is assumed.
 * The caller enforces visibility, survival and navigation constraints.
 */
public final class HunterEncounterPolicy {
    public static final int MAX_MEMBERS = 12;
    public enum Role { LEADER, FLANKER, RANGED, COMPANION, RECOVER }
    public record Member(UUID id, boolean ranged, boolean melee, double health) {}
    public record Assignment(UUID id, Role role) {}

    /** Keep only a bounded, deterministic local sample; always include the caller. */
    public static <T> List<T> sampleLocalPeers(Iterable<T> candidates, T self, Function<T, UUID> id) {
        var order = Comparator.comparing(id);
        int cap = MAX_MEMBERS - 1;
        var queue = new PriorityQueue<T>(cap, order.reversed());
        UUID selfId = id.apply(self);
        for (T other : candidates) {
            if (other == null || selfId.equals(id.apply(other))) continue;
            if (queue.size() < cap) queue.add(other);
            else if (order.compare(other, queue.peek()) < 0) {
                queue.poll();
                queue.add(other);
            }
        }
        var result = new ArrayList<T>(queue);
        result.add(self);
        result.sort(order);
        return List.copyOf(result);
    }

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
                        .findFirst().orElseGet(() -> sorted.stream()
                                .filter(m -> m.health() >= 0.30).findFirst().orElse(sorted.get(0))));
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

    /** A role is an optional preference and can never override survival. */
    public static Maneuver applyRole(Maneuver personal, Role role, boolean visible,
                                     double health, int squadSize, double distance,
                                     boolean inWater, boolean cooldownReady) {
        if (!visible) return Maneuver.PRESS;
        if (personal == Maneuver.RETREAT) return personal;
        if (role == Role.RECOVER || health < 0.40) return Maneuver.PRESS;
        if (role == Role.FLANKER && squadSize >= 3 && distance >= 3.5 && distance <= 10.0
                && !inWater && cooldownReady) return Maneuver.FLANK;
        return personal;
    }

    /** Verified outcomes may lengthen only optional flank cadence, never retreat. */
    public static int flankCooldown(SwarmExperienceMemory.Estimate estimate,
                                    SwarmPerformanceGovernorPolicy.Mode mode) {
        if (mode == SwarmPerformanceGovernorPolicy.Mode.CRITICAL) return 120;
        return estimate != null && estimate.confidence() >= 0.60 && estimate.successRate() < 0.35
                ? 120 : 60;
    }

    private HunterEncounterPolicy() {}
}
