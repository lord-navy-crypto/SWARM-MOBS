package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmAgentArchetype;
import dev.swarmmobs.agent.SwarmRole;
import dev.swarmmobs.algorithm.SwarmCombatPlanner.Vec2;
import java.util.List;

/**
 * Decentralized in-game route spacing for all four vanilla Minecraft swarm
 * archetypes. This only proposes short lateral positions; the world caller
 * must validate collision, footing and, for Skeletons, a safe shot corridor.
 * Existing target observations, vanilla attacks and PathNavigation own combat.
 */
public final class SwarmFourSpeciesRoutePolicy {
    public static final double LATERAL_STEP_BLOCKS = 2.25;
    public static final double OCCUPIED_RADIUS_BLOCKS = 2.0;
    public record Options(Vec2 original, Vec2 left, Vec2 right,
            int originalOccupancy, int leftOccupancy, int rightOccupancy,
            boolean eligible) {}

    public record Choice(Vec2 destination, int side, boolean changed,
            int originalOccupancy, int finalOccupancy) {}

    public static Options propose(SwarmAgentArchetype archetype,
            Vec2 self, Vec2 planned, Vec2 observedTarget, Vec2 heading,
            List<Vec2> trafficPeers, double confidence,
            boolean directlyObserved, boolean enabled) {
        Options no = new Options(planned, planned, planned, 0, 0, 0, false);
        if (!enabled || !directlyObserved || archetype == null
                || !finite(self) || !finite(planned) || !finite(observedTarget)
                || !finite(heading)
                || !Double.isFinite(confidence) || confidence < 0.70
                || trafficPeers == null || trafficPeers.isEmpty()) {
            return no;
        }
        double headingLengthSquared = heading.x() * heading.x()
                + heading.z() * heading.z();
        if (!Double.isFinite(headingLengthSquared)
                || headingLengthSquared < 1.0e-4) {
            return no;
        }
        double targetDx = self.x() - observedTarget.x();
        double targetDz = self.z() - observedTarget.z();
        double targetDistanceSquared = targetDx * targetDx + targetDz * targetDz;
        double minimumAttackDistance = minNativeAttackProtection(archetype);
        if (!Double.isFinite(targetDistanceSquared)
                || targetDistanceSquared <= minimumAttackDistance * minimumAttackDistance) {
            return no;
        }
        int base = countNear(planned, trafficPeers);
        if (base == 0) return no;

        Vec2 forward = heading.scale(1.0 / Math.sqrt(headingLengthSquared));
        Vec2 side = new Vec2(-forward.z(), forward.x());
        Vec2 left = planned.add(side.scale(LATERAL_STEP_BLOCKS));
        Vec2 right = planned.add(side.scale(-LATERAL_STEP_BLOCKS));
        int l = countNear(left, trafficPeers);
        int r = countNear(right, trafficPeers);
        return new Options(planned, left, right, base, l, r,
                l < base || r < base);
    }

    /** Compatibility overload for callers without an explicit tactical role. */
    public static Choice choose(Options o, boolean leftWorldSafe,
            boolean rightWorldSafe, int previousSide, int stableSlot) {
        return choose(o, leftWorldSafe, rightWorldSafe, previousSide, stableSlot, null);
    }

    /**
     * Return the original route when terrain or occupancy cannot improve.
     * Role preference separates left/right flankers; prior lanes remain stable
     * unless the other candidate is materially less crowded.
     */
    public static Choice choose(Options o, boolean leftWorldSafe,
            boolean rightWorldSafe, int previousSide, int stableSlot,
            SwarmRole role) {
        if (o == null) return new Choice(null, 0, false, 0, 0);
        Choice no = new Choice(o.original(), 0, false,
                o.originalOccupancy(), o.originalOccupancy());
        if (!o.eligible()) return no;
        boolean left = leftWorldSafe && o.leftOccupancy() < o.originalOccupancy();
        boolean right = rightWorldSafe && o.rightOccupancy() < o.originalOccupancy();
        if (!left && !right) return no;
        if (left && right) {
            int preferred = preferredSide(role, stableSlot);
            // Existing side memory wins a one-peer tie to avoid route jitter.
            if (previousSide > 0 && o.leftOccupancy() <= o.rightOccupancy() + 1) {
                preferred = 1;
            } else if (previousSide < 0
                    && o.rightOccupancy() <= o.leftOccupancy() + 1) {
                preferred = -1;
            } else if (preferred > 0
                    && o.leftOccupancy() > o.rightOccupancy() + 1) {
                preferred = -1;
            } else if (preferred < 0
                    && o.rightOccupancy() > o.leftOccupancy() + 1) {
                preferred = 1;
            }
            return new Choice(preferred > 0 ? o.left() : o.right(),
                    preferred, true, o.originalOccupancy(),
                    preferred > 0 ? o.leftOccupancy() : o.rightOccupancy());
        }
        return new Choice(left ? o.left() : o.right(),
                left ? 1 : -1, true, o.originalOccupancy(),
                left ? o.leftOccupancy() : o.rightOccupancy());
    }

    /** +1 means the left candidate; -1 means the right candidate. */
    private static int preferredSide(SwarmRole role, int stableSlot) {
        if (role == SwarmRole.FLANK_LEFT) return 1;
        if (role == SwarmRole.FLANK_RIGHT) return -1;
        boolean even = Math.floorMod(stableSlot, 2) == 0;
        if (role == SwarmRole.REAR_PRESSURE || role == SwarmRole.RANGED_SUPPORT) {
            return even ? -1 : 1;
        }
        return even ? 1 : -1;
    }

    private static int countNear(Vec2 point, List<Vec2> peers) {
        int count = 0;
        double r2 = OCCUPIED_RADIUS_BLOCKS * OCCUPIED_RADIUS_BLOCKS;
        for (Vec2 peer : peers) {
            if (finite(peer)) {
                double dx = point.x() - peer.x();
                double dz = point.z() - peer.z();
                if (dx * dx + dz * dz < r2) count++;
            }
        }
        return count;
    }

    private static double minNativeAttackProtection(SwarmAgentArchetype archetype) {
        return switch (archetype) {
            case ASSAULT, FLANKER -> 4.5;
            case RANGED_SUPPORT -> 8.0;
            case BREACHER -> 6.0;
        };
    }

    private static boolean finite(Vec2 p) {
        return p != null && Double.isFinite(p.x()) && Double.isFinite(p.z());
    }

    private SwarmFourSpeciesRoutePolicy() {}
}
