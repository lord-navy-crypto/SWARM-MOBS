package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmAgentArchetype;
import dev.swarmmobs.agent.SwarmRole;
import dev.swarmmobs.agent.SwarmTaskType;
import java.util.List;
import java.util.UUID;

/**
 * Decentralized Minecraft NPC replacement of missing flank roles.
 *
 * Each mob uses only the already sampled same-target teammates. It does not
 * create a central squad leader, issue real-world tactics, change the target,
 * bypass vanilla attacks or require a new entity scan.
 */
public final class SwarmLocalRoleCoveragePolicy {
    public record Member(UUID id, SwarmAgentArchetype archetype,
                         SwarmRole role, SwarmTaskType task, boolean routeFailed) {
        public Member(UUID id, SwarmAgentArchetype archetype,
                SwarmRole role, SwarmTaskType task) {
            this(id, archetype, role, task, false);
        }
    }

    public record Coverage(SwarmRole role, boolean fillingMissingFlank,
                           boolean frontAnchor, int availableAssaults) {}

    public static Coverage choose(UUID selfId, SwarmAgentArchetype selfType,
            SwarmTaskType currentTask, SwarmRole baseline, List<Member> nearby,
            boolean coordinating) {
        SwarmRole original = baseline == null ? SwarmRole.CHASER : baseline;
        Coverage ordinary = new Coverage(original, false, false, 0);
        if (!coordinating || selfId == null || selfType != SwarmAgentArchetype.ASSAULT
                || isCommittedWorker(currentTask) || nearby == null) {
            return ordinary;
        }

        // The currently observed Spider role, rather than its expected rank,
        // determines which flank is actually covered right now.
        boolean leftCovered = false;
        boolean rightCovered = false;
        // The local roster is already capped by the sensing budget (normally
        // 12). Deduplicate eligible Assault UUIDs with a bounded scan instead
        // of allocating a HashSet for every mob on every planning update.
        int rank = 0;
        int availableAssaults = 1; // this agent
        for (int i = 0; i < nearby.size(); i++) {
            Member member = nearby.get(i);
            if (member == null || member.id() == null
                    || member.id().equals(selfId)) continue;
            if (member.archetype() == SwarmAgentArchetype.FLANKER
                    && !member.routeFailed()) {
                if (member.role() == SwarmRole.FLANK_LEFT) leftCovered = true;
                if (member.role() == SwarmRole.FLANK_RIGHT) rightCovered = true;
            } else if (member.archetype() == SwarmAgentArchetype.ASSAULT
                    && !isCommittedWorker(member.task())) {
                boolean duplicate = false;
                for (int prior = 0; prior < i; prior++) {
                    Member earlier = nearby.get(prior);
                    if (earlier != null && member.id().equals(earlier.id())
                            && earlier.archetype() == SwarmAgentArchetype.ASSAULT
                            && !isCommittedWorker(earlier.task())) {
                        duplicate = true;
                        break;
                    }
                }
                if (!duplicate) {
                    availableAssaults++;
                    if (member.id().compareTo(selfId) < 0) rank++;
                }
            }
        }
        if (leftCovered && rightCovered) return ordinary;
        if (availableAssaults < 2) return ordinary;

        // Keep one eligible Zombie attacking from the front. Next eligible
        // Zombies fill currently vacant sides deterministically by UUID.
        if (rank == 0) {
            return new Coverage(SwarmRole.CHASER, false,
                    original != SwarmRole.CHASER, availableAssaults);
        }
        int firstFiller = 1;
        if (!leftCovered) {
            if (rank == firstFiller) {
                return new Coverage(SwarmRole.FLANK_LEFT,
                        true, false, availableAssaults);
            }
            firstFiller++;
        }
        if (!rightCovered && rank == firstFiller) {
            return new Coverage(SwarmRole.FLANK_RIGHT,
                    true, false, availableAssaults);
        }
        return new Coverage(original, false, false, availableAssaults);
    }

    /**
     * Reassign a Zombie whose current flank has repeatedly been rejected by
     * real Minecraft navigation. A healthy alternate flank wins; competing
     * failed Zombies use UUID order so only one claims the vacant side.
     */
    /**
     * Keep a healthy established assault role across ordinary local-roster
     * churn. Only move a Zombie off a flank when a healthy Spider has taken
     * that exact side; then fill the opposite side if it is genuinely vacant.
     * New/unassigned Zombies still use the deterministic initial allocator.
     */
    public static Coverage chooseStable(UUID selfId, SwarmAgentArchetype selfType,
            SwarmTaskType currentTask, SwarmRole baseline, SwarmRole currentRole,
            boolean roleInitialized, List<Member> nearby, boolean coordinating) {
        Coverage candidate = choose(selfId, selfType, currentTask, baseline,
                nearby, coordinating);
        if (!coordinating || selfId == null
                || selfType != SwarmAgentArchetype.ASSAULT
                || isCommittedWorker(currentTask) || !roleInitialized
                || nearby == null) {
            return candidate;
        }

        SwarmRole held = currentRole == null ? baseline : currentRole;
        if (held == null) held = SwarmRole.CHASER;
        // A changed specialization/task role is an intentional new candidate;
        // the assignment lease/hysteresis layer decides when it can commit.
        if (baseline != null && baseline != held) return candidate;
        if (held == SwarmRole.CHASER) {
            return new Coverage(held, false, false, candidate.availableAssaults());
        }
        if (held != SwarmRole.FLANK_LEFT && held != SwarmRole.FLANK_RIGHT) {
            return candidate;
        }

        SwarmRole opposite = held == SwarmRole.FLANK_LEFT
                ? SwarmRole.FLANK_RIGHT : SwarmRole.FLANK_LEFT;
        boolean currentCoveredBySpider = false;
        boolean oppositeCovered = false;
        boolean lowerIdAssaultStillOnCurrentSide = false;
        for (Member member : nearby) {
            if (member == null || member.id() == null
                    || member.id().equals(selfId)
                    || isCommittedWorker(member.task())
                    || member.routeFailed()) continue;
            if (member.archetype() == SwarmAgentArchetype.FLANKER) {
                if (member.role() == held) currentCoveredBySpider = true;
                if (member.role() == opposite) oppositeCovered = true;
            } else if (member.archetype() == SwarmAgentArchetype.ASSAULT) {
                if (member.role() == opposite) oppositeCovered = true;
                if (member.role() == held && member.id().compareTo(selfId) < 0) {
                    lowerIdAssaultStillOnCurrentSide = true;
                }
            }
        }
        if (!currentCoveredBySpider) {
            return new Coverage(held, false, false, candidate.availableAssaults());
        }
        if (oppositeCovered || lowerIdAssaultStillOnCurrentSide) {
            return new Coverage(SwarmRole.REAR_PRESSURE, false, false,
                    candidate.availableAssaults());
        }
        return new Coverage(opposite, true, false, candidate.availableAssaults());
    }

    public static SwarmRole recoverFailedAssaultFlank(
            UUID self, SwarmTaskType selfTask, SwarmRole current,
            List<Member> nearby, boolean selfRouteFailed,
            boolean recoveryAlreadyAttempted, boolean coordinating) {
        SwarmRole normal = current == null ? SwarmRole.CHASER : current;
        if (!coordinating || self == null || isCommittedWorker(selfTask)
                || !selfRouteFailed
                || (normal != SwarmRole.FLANK_LEFT && normal != SwarmRole.FLANK_RIGHT)) {
            return normal;
        }
        if (recoveryAlreadyAttempted) return SwarmRole.REAR_PRESSURE;

        SwarmRole alternate = normal == SwarmRole.FLANK_LEFT
                ? SwarmRole.FLANK_RIGHT : SwarmRole.FLANK_LEFT;
        if (nearby != null) {
            for (Member member : nearby) {
                if (member == null || member.id() == null
                        || member.id().equals(self)
                        || isCommittedWorker(member.task())
                        || (member.archetype() != SwarmAgentArchetype.ASSAULT
                            && member.archetype() != SwarmAgentArchetype.FLANKER)) {
                    continue;
                }
                if (member.role() == alternate
                        && (!member.routeFailed() || member.id().compareTo(self) < 0)) {
                    return SwarmRole.REAR_PRESSURE;
                }
                if (member.role() == normal && member.routeFailed()
                        && member.id().compareTo(self) < 0) {
                    return SwarmRole.REAR_PRESSURE;
                }
            }
        }
        return alternate;
    }

    private static boolean isCommittedWorker(SwarmTaskType task) {
        return task == SwarmTaskType.ENGINEERING || task == SwarmTaskType.MATERIAL;
    }

    private SwarmLocalRoleCoveragePolicy() {}
}
