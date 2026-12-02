package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmAgentArchetype;
import dev.swarmmobs.agent.SwarmRole;
import dev.swarmmobs.algorithm.SwarmCombatPlanner.Vec2;
import java.util.List;

/**
 * Local Minecraft waypoint selection to keep crowded Zombie packs from all
 * trying the same square. Only positions of nearby same-target mobs and an
 * already observed target direction are used. No new entity scans.
 */
public final class SwarmPackDecongestionPolicy {
    public static final double DIVERSION_BLOCKS = 2.5;
    public static final double NEAR_PEER_BLOCKS = 3.0;
    public static final double LANE_CLEARANCE_BLOCKS = 1.75;

    public record Choice(int side, boolean active, int leftOccupancy,
                         int rightOccupancy) {}

    public static Choice choose(Vec2 self, Vec2 baseDestination, Vec2 forward,
                                List<Vec2> sameTargetPeers, SwarmRole role,
                                SwarmAgentArchetype archetype, int stableSlot,
                                int previousSide, boolean eligible) {
        Choice no = new Choice(0, false, 0, 0);
        if (!eligible || archetype != SwarmAgentArchetype.ASSAULT
                || role != SwarmRole.CHASER
                || !finite(self) || !finite(baseDestination) || !finite(forward)
                || forward.length() < 0.01 || sameTargetPeers == null
                || sameTargetPeers.size() < 3) {
            return no;
        }
        int nearby = 0;
        for (Vec2 peer : sameTargetPeers) {
            if (finite(peer)
                    && distanceSquared(self, peer) < NEAR_PEER_BLOCKS * NEAR_PEER_BLOCKS) {
                nearby++;
            }
        }
        if (nearby < 2) return no;

        Vec2 direction = forward.normalized();
        Vec2 right = new Vec2(direction.z(), -direction.x());
        Vec2 plus = baseDestination.add(right.scale(DIVERSION_BLOCKS));
        Vec2 minus = baseDestination.add(right.scale(-DIVERSION_BLOCKS));
        int rightCount = countNear(plus, sameTargetPeers);
        int leftCount = countNear(minus, sameTargetPeers);

        // Stable preference requires a measurable difference of at least two
        // other mobs before an already selected lane may switch.
        int side = chooseSide(rightCount, leftCount, stableSlot, previousSide);
        return new Choice(side, true, leftCount, rightCount);
    }

    /**
     * The preferred crowd lane is only a proposal. World feasibility must
     * be checked by the caller (loaded chunks, footing, headroom) before a
     * waypoint is applied; a blocked lane must never stall the NPC.
     */
    public static Choice chooseFeasible(Choice proposed, boolean rightWalkable,
            boolean leftWalkable) {
        if (proposed == null || !proposed.active()) {
            return new Choice(0, false, 0, 0);
        }
        if (!rightWalkable && !leftWalkable) {
            return new Choice(0, false,
                    proposed.leftOccupancy(), proposed.rightOccupancy());
        }
        int side = proposed.side();
        if (side > 0 && rightWalkable || side < 0 && leftWalkable) {
            return proposed;
        }
        return new Choice(rightWalkable ? 1 : -1, true,
                proposed.leftOccupancy(), proposed.rightOccupancy());
    }

    public static Vec2 waypoint(Vec2 base, Vec2 forward, int side) {
        if (!finite(base) || !finite(forward) || forward.length() < 0.01
                || side == 0) return base;
        Vec2 unit = forward.normalized();
        Vec2 right = new Vec2(unit.z(), -unit.x());
        return base.add(right.scale((side > 0 ? 1.0 : -1.0) * DIVERSION_BLOCKS));
    }

    /**
     * Dense same-target groups can spread their existing role-specific routes
     * across a less occupied side lane. The lane axis follows this agent's
     * actual approach vector, not the target's facing direction, so left/right
     * roles do not all receive the same world-space offset.
     *
     * This is a local waypoint preference only: callers still check loaded
     * terrain and Minecraft PathNavigation remains authoritative.
     */
    public static Choice chooseForApproach(
            Vec2 self,
            Vec2 baseDestination,
            List<Vec2> sameTargetPeers,
            SwarmRole role,
            SwarmAgentArchetype archetype,
            int stableSlot,
            int previousSide,
            boolean eligible
    ) {
        Choice no = new Choice(0, false, 0, 0);
        boolean assault = archetype == SwarmAgentArchetype.ASSAULT;
        boolean spiderFlanker = archetype == SwarmAgentArchetype.FLANKER
                && (role == SwarmRole.FLANK_LEFT || role == SwarmRole.FLANK_RIGHT);
        if (!eligible || (!assault && !spiderFlanker)
                || role == null || role == SwarmRole.RANGED_SUPPORT
                || !finite(self) || !finite(baseDestination)
                || sameTargetPeers == null || sameTargetPeers.size() < 3) {
            return no;
        }

        Vec2 approach = baseDestination.subtract(self);
        double lengthSquared = approach.x() * approach.x() + approach.z() * approach.z();
        if (!Double.isFinite(lengthSquared) || lengthSquared < 1.0e-4) return no;
        double inverseLength = 1.0 / Math.sqrt(lengthSquared);
        Vec2 right = new Vec2(approach.z() * inverseLength,
                -approach.x() * inverseLength);

        double nearRadiusSquared = NEAR_PEER_BLOCKS * NEAR_PEER_BLOCKS;
        int nearby = 0;
        for (Vec2 peer : sameTargetPeers) {
            if (finite(peer) && distanceSquared(self, peer) < nearRadiusSquared) {
                nearby++;
            }
        }
        // Restrict the extra lane probes to genuinely dense local encounters.
        if (nearby < 3) return no;

        Vec2 rightCandidate = baseDestination.add(right.scale(DIVERSION_BLOCKS));
        Vec2 leftCandidate = baseDestination.add(right.scale(-DIVERSION_BLOCKS));
        int rightCount = countNear(rightCandidate, sameTargetPeers);
        int leftCount = countNear(leftCandidate, sameTargetPeers);
        int side = chooseSide(rightCount, leftCount, stableSlot, previousSide);
        return new Choice(side, true, leftCount, rightCount);
    }

    /** Side-step perpendicular to this mob's actual approach corridor. */
    public static Vec2 waypointAlongApproach(Vec2 base, Vec2 self, int side) {
        if (!finite(base) || !finite(self) || side == 0) return base;
        Vec2 approach = base.subtract(self);
        double lengthSquared = approach.x() * approach.x() + approach.z() * approach.z();
        if (!Double.isFinite(lengthSquared) || lengthSquared < 1.0e-4) return base;
        double inverseLength = 1.0 / Math.sqrt(lengthSquared);
        Vec2 right = new Vec2(approach.z() * inverseLength,
                -approach.x() * inverseLength);
        return base.add(right.scale((side > 0 ? 1.0 : -1.0) * DIVERSION_BLOCKS));
    }

    private static int chooseSide(int rightCount, int leftCount,
            int stableSlot, int previousSide) {
        if (previousSide > 0 && rightCount <= leftCount + 1) return 1;
        if (previousSide < 0 && leftCount <= rightCount + 1) return -1;
        if (rightCount < leftCount) return 1;
        if (leftCount < rightCount) return -1;
        return Math.floorMod(stableSlot, 2) == 0 ? 1 : -1;
    }

    private static int countNear(Vec2 waypoint, List<Vec2> peers) {
        int count = 0;
        double radiusSquared = LANE_CLEARANCE_BLOCKS * LANE_CLEARANCE_BLOCKS;
        for (Vec2 peer : peers) {
            if (finite(peer) && distanceSquared(peer, waypoint) < radiusSquared) count++;
        }
        return count;
    }

    private static double distanceSquared(Vec2 first, Vec2 second) {
        double dx = first.x() - second.x();
        double dz = first.z() - second.z();
        return dx * dx + dz * dz;
    }

    private static boolean finite(Vec2 v) {
        return v != null && Double.isFinite(v.x()) && Double.isFinite(v.z());
    }

    private SwarmPackDecongestionPolicy() {}
}
