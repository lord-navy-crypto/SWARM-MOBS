package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmAgentArchetype;

/**
 * Species-specific locomotion tuning only. This policy changes no attacks,
 * targeting, damage, projectile behavior, or Creeper fuse rules.
 */
public final class SwarmSpeciesNavigationPolicy {
    public record Profile(
            double obstacleLateralScale,
            double recoveryLateralScale,
            double congestionPenaltyScale,
            int repeatedFailureThreshold,
            long failureMemoryTicks
    ) {
        public Profile {
            if (!Double.isFinite(obstacleLateralScale) || obstacleLateralScale <= 0
                    || !Double.isFinite(recoveryLateralScale) || recoveryLateralScale <= 0
                    || !Double.isFinite(congestionPenaltyScale) || congestionPenaltyScale < 0
                    || repeatedFailureThreshold < 1 || failureMemoryTicks < 1) {
                throw new IllegalArgumentException("invalid species navigation profile");
            }
        }
    }

    private static final Profile ASSAULT =
            new Profile(1.0, 1.0, 1.0, 2, 140);
    private static final Profile RANGED_SUPPORT =
            new Profile(1.10, 1.10, 1.15, 2, 160);
    private static final Profile FLANKER =
            new Profile(1.25, 1.30, 0.90, 2, 100);
    private static final Profile BREACHER =
            new Profile(0.85, 0.85, 1.10, 3, 200);

    public static Profile profile(SwarmAgentArchetype archetype) {
        if (archetype == null) return ASSAULT;
        return switch (archetype) {
            case FLANKER -> FLANKER;
            case RANGED_SUPPORT -> RANGED_SUPPORT;
            case BREACHER -> BREACHER;
            case ASSAULT -> ASSAULT;
        };
    }

    private SwarmSpeciesNavigationPolicy() {}
}
