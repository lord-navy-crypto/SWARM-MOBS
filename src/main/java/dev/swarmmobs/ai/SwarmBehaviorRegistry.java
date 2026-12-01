package dev.swarmmobs.ai;

import java.util.Map;
import java.util.Set;

/**
 * Static allow-list mapping coarse strategy modes to deterministic execution
 * capabilities. Returned sets are immutable and safe to share between agents.
 */
public final class SwarmBehaviorRegistry {
    private static final Map<SwarmStrategyDecision.Mode, Set<SwarmCognitiveBehavior>> ALLOWED =
            Map.of(
                    SwarmStrategyDecision.Mode.BASELINE, Set.of(),
                    SwarmStrategyDecision.Mode.ENCIRCLE, Set.of(
                            SwarmCognitiveBehavior.TASK_ALLOCATION,
                            SwarmCognitiveBehavior.ROLE_SELECTION,
                            SwarmCognitiveBehavior.FORMATION_CONTROL
                    ),
                    SwarmStrategyDecision.Mode.CONCENTRATE, Set.of(
                            SwarmCognitiveBehavior.TASK_ALLOCATION,
                            SwarmCognitiveBehavior.ROLE_SELECTION,
                            SwarmCognitiveBehavior.FORMATION_CONTROL
                    ),
                    SwarmStrategyDecision.Mode.REGROUP, Set.of(
                            SwarmCognitiveBehavior.TASK_ALLOCATION,
                            SwarmCognitiveBehavior.FORMATION_CONTROL
                    ),
                    SwarmStrategyDecision.Mode.SEARCH, Set.of(
                            SwarmCognitiveBehavior.TASK_ALLOCATION,
                            SwarmCognitiveBehavior.FORMATION_CONTROL,
                            SwarmCognitiveBehavior.SEARCH_COVERAGE
                    )
            );

    public static Set<SwarmCognitiveBehavior> allowedBehaviors(
            SwarmStrategyDecision.Mode mode
    ) {
        return mode == null ? Set.of() : ALLOWED.getOrDefault(mode, Set.of());
    }

    public static boolean allows(
            SwarmStrategyDecision.Mode mode,
            SwarmCognitiveBehavior behavior
    ) {
        return behavior != null && allowedBehaviors(mode).contains(behavior);
    }

    private SwarmBehaviorRegistry() {}
}
