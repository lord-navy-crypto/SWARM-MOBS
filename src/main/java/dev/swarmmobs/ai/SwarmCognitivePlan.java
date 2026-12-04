package dev.swarmmobs.ai;

import java.util.EnumSet;
import java.util.Set;

/**
 * Immutable, bounded high-level plan shared by the local entity planners.
 * It contains no entity coordinates, path nodes, attack commands, or mutable
 * world references.
 */
public record SwarmCognitivePlan(
        SwarmStrategyDecision decision,
        long issuedAtTick,
        long expiresAtTick,
        int minimumGroupSize,
        Set<SwarmCognitiveBehavior> allowedBehaviors
) {
    private static final SwarmCognitivePlan INACTIVE = new SwarmCognitivePlan(
            SwarmStrategyDecision.baseline(
                    "deterministic-active-baseline",
                    "No active cognitive plan; deterministic behavior is in force."
            ),
            Long.MIN_VALUE,
            Long.MIN_VALUE,
            1,
            Set.of()
    );

    public SwarmCognitivePlan {
        decision = decision == null
                ? SwarmStrategyDecision.baseline("unknown", "Missing strategy decision.")
                : decision.sanitized();
        minimumGroupSize = Math.max(1, Math.min(64, minimumGroupSize));
        EnumSet<SwarmCognitiveBehavior> safeBehaviors =
                EnumSet.noneOf(SwarmCognitiveBehavior.class);
        if (allowedBehaviors != null) {
            Set<SwarmCognitiveBehavior> registered =
                    SwarmBehaviorRegistry.allowedBehaviors(decision.mode());
            for (SwarmCognitiveBehavior behavior : allowedBehaviors) {
                if (registered.contains(behavior)) {
                    safeBehaviors.add(behavior);
                }
            }
        }
        allowedBehaviors = Set.copyOf(safeBehaviors);
    }

    public static SwarmCognitivePlan inactive() {
        return INACTIVE;
    }

    public SwarmStrategyDecision.Mode mode() {
        return decision.mode();
    }

    public boolean allows(SwarmCognitiveBehavior behavior) {
        return behavior != null && allowedBehaviors.contains(behavior);
    }

    public boolean isApplicable(long gameTick, int localGroupSize) {
        return mode() != SwarmStrategyDecision.Mode.BASELINE
                && gameTick >= issuedAtTick
                && gameTick < expiresAtTick
                && localGroupSize >= minimumGroupSize;
    }
}
