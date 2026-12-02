package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmLocalComposition;
import java.util.List;
import java.util.UUID;

/** Stable overwatch and crossfire lane assignment for same-target Skeletons. */
public final class SwarmSkeletonTacticsPolicy {
    public enum Mode { SEARCH_RELAY, SOLO_SUPPORT, OVERWATCH, CROSS_FIRE }

    public record Decision(Mode mode, int preferredLaneSide,
            double formationRadiusMultiplier, int localSkeletonCount) {}

    public static Decision choose(UUID self, List<UUID> sameTargetSkeletons,
            SwarmLocalComposition composition,
            SwarmCombinedArmsPolicy.Plan operation,
            boolean searchMode, double confidence) {
        Roster roster = roster(self, sameTargetSkeletons);
        int side = laneSide(self, roster);
        int count = roster.count();
        if (searchMode) return new Decision(Mode.SEARCH_RELAY, side, 1.0, count);
        if (composition == null || !Double.isFinite(confidence) || confidence < 0.55) {
            return new Decision(Mode.SOLO_SUPPORT, side, 1.0, count);
        }
        if (count >= 2) return new Decision(Mode.CROSS_FIRE, side, 1.12, count);
        if (operation != null && operation.skeletonOverwatch()) {
            return new Decision(Mode.OVERWATCH, side, 1.08, count);
        }
        return new Decision(Mode.SOLO_SUPPORT, side, 1.0, count);
    }

    /** Opposite signs are assigned to adjacent UUID-ranked Skeletons. */
    public static int preferredSide(UUID self, List<UUID> peers) {
        return laneSide(self, roster(self, peers));
    }

    private record Roster(int count, int rank) {}

    /**
     * The locally sensed Skeleton roster is small and bounded. Count unique
     * UUIDs and rank self in one pass without allocating/sorting two lists.
     */
    private static Roster roster(UUID self, List<UUID> peers) {
        int count = self == null ? 0 : 1;
        int rank = 0;
        if (peers == null) return new Roster(count, rank);
        for (int i = 0; i < peers.size(); i++) {
            UUID peer = peers.get(i);
            if (peer == null || peer.equals(self)) continue;
            boolean duplicate = false;
            for (int prior = 0; prior < i; prior++) {
                if (peer.equals(peers.get(prior))) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                count++;
                if (self != null && peer.compareTo(self) < 0) rank++;
            }
        }
        return new Roster(count, rank);
    }

    private static int laneSide(UUID self, Roster roster) {
        if (self == null) return 1;
        return Math.floorMod(roster.rank(), 2) == 0 ? -1 : 1;
    }

    private SwarmSkeletonTacticsPolicy() {}
}
