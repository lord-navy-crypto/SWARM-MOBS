package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmRole;
import java.util.List;
import java.util.UUID;

/**
 * Locally observed, decentralized Minecraft Spider flank coverage.
 * Stable UUID order yields both sides without a squad commander, global
 * searches, teleportation, extra attacks or a battle turn system.
 */
public final class SwarmSpiderFlankBalancePolicy {
    public record Member(UUID id, SwarmRole role, boolean routeFailed) {}
    /**
     * Runtime lane selection: once an agent owns a flank for the current
     * target, ordinary roster arrivals/departures do not reshuffle it.
     * Rebalancing a missing side is the responsibility of assault coverage;
     * a Spider only changes lane through the explicit failed-route recovery.
     */
    public static SwarmRole chooseStable(UUID self, SwarmRole currentRole,
            SwarmRole initialCandidate, List<UUID> sameTargetSpiders,
            boolean coordinating, boolean roleInitialized) {
        SwarmRole current = currentRole == null ? SwarmRole.CHASER : currentRole;
        if (!coordinating || self == null || sameTargetSpiders == null) {
            return initialCandidate == null ? current : initialCandidate;
        }
        if (roleInitialized && (current == SwarmRole.FLANK_LEFT
                || current == SwarmRole.FLANK_RIGHT)) {
            // A stable specialization change is intentional; otherwise keep
            // the established flank despite local peer roster churn.
            return initialCandidate == null || initialCandidate == current
                    ? current : initialCandidate;
        }
        return choose(self, initialCandidate, sameTargetSpiders, true);
    }

    public static SwarmRole choose(UUID self, SwarmRole existing,
            List<UUID> sameTargetSpiders, boolean coordinating) {
        SwarmRole normal = existing == null ? SwarmRole.FLANK_LEFT : existing;
        if (!coordinating || self == null || sameTargetSpiders == null) {
            return normal;
        }
        int rank = 0;
        int uniquePeers = 0;
        for (int i = 0; i < sameTargetSpiders.size(); i++) {
            UUID peer = sameTargetSpiders.get(i);
            if (peer == null || peer.equals(self)) continue;
            boolean duplicate = false;
            for (int prior = 0; prior < i; prior++) {
                if (peer.equals(sameTargetSpiders.get(prior))) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                uniquePeers++;
                if (peer.compareTo(self) < 0) rank++;
            }
        }
        if (uniquePeers == 0) return normal;
        return Math.floorMod(rank, 2) == 0
                ? SwarmRole.FLANK_LEFT : SwarmRole.FLANK_RIGHT;
    }

    /**
     * A Spider with two real rejected PLAN commands tries the opposite flank
     * once. It does not collide with a healthy Spider already covering that
     * side; if the alternate side is occupied, or a prior recovery attempt
     * also failed, it becomes rear pressure so another species can fill the
     * vacant flank. Failed peers on the same side are UUID-ranked to avoid
     * sending an entire failed cohort to the same alternate lane.
     */
    public static SwarmRole recoverFailedFlank(UUID self, SwarmRole current,
            List<Member> sameTargetSpiders, boolean selfRouteFailed,
            boolean recoveryAlreadyAttempted, boolean coordinating) {
        SwarmRole normal = current == null ? SwarmRole.FLANK_LEFT : current;
        if (!coordinating || self == null || !selfRouteFailed
                || (normal != SwarmRole.FLANK_LEFT && normal != SwarmRole.FLANK_RIGHT)) {
            return normal;
        }
        if (recoveryAlreadyAttempted) return SwarmRole.REAR_PRESSURE;

        SwarmRole alternate = normal == SwarmRole.FLANK_LEFT
                ? SwarmRole.FLANK_RIGHT : SwarmRole.FLANK_LEFT;
        if (sameTargetSpiders != null) {
            for (Member peer : sameTargetSpiders) {
                if (peer == null || peer.id() == null || peer.id().equals(self)) continue;
                if (peer.role() == alternate && !peer.routeFailed()) {
                    return SwarmRole.REAR_PRESSURE;
                }
                if (peer.role() == normal && peer.routeFailed()
                        && peer.id().compareTo(self) < 0) {
                    return SwarmRole.REAR_PRESSURE;
                }
            }
        }
        return alternate;
    }

    private SwarmSpiderFlankBalancePolicy() {}
}
