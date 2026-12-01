package dev.swarmmobs.ai;

import dev.swarmmobs.agent.SwarmAgentArchetype;
import dev.swarmmobs.agent.SwarmLocalComposition;
import dev.swarmmobs.agent.SwarmRole;
import dev.swarmmobs.agent.SwarmTaskType;

/**
 * Single gateway between an external high-level recommendation and gameplay.
 *
 * The director converts a sanitized recommendation into an immutable,
 * time-bounded plan, then exposes only allow-listed deterministic adjustments.
 * It never reads the Minecraft world or performs navigation itself.
 */
public final class SwarmCognitiveDirector {
    private static final int MAX_PLAN_TTL_TICKS = 2400;

    public static SwarmCognitivePlan createPlan(
            SwarmStrategyDecision rawDecision,
            long gameTick,
            int ttlTicks
    ) {
        SwarmStrategyDecision decision = rawDecision == null
                ? SwarmStrategyDecision.baseline("unknown", "Missing AI decision.")
                : rawDecision.sanitized();

        long issuedAt = Math.max(0L, gameTick);
        int ttl = Math.max(1, Math.min(MAX_PLAN_TTL_TICKS, ttlTicks));
        long expiresAt = issuedAt > Long.MAX_VALUE - ttl
                ? Long.MAX_VALUE
                : issuedAt + ttl;

        int minimumGroupSize = switch (decision.mode()) {
            case ENCIRCLE, CONCENTRATE, REGROUP -> 2;
            case BASELINE, SEARCH -> 1;
        };

        return new SwarmCognitivePlan(
                decision,
                issuedAt,
                expiresAt,
                minimumGroupSize,
                SwarmBehaviorRegistry.allowedBehaviors(decision.mode())
        );
    }

    public static boolean isApplicable(
            SwarmCognitivePlan plan,
            long gameTick,
            int localGroupSize
    ) {
        return plan != null && plan.isApplicable(gameTick, localGroupSize);
    }

    public static boolean allows(
            SwarmCognitivePlan plan,
            SwarmCognitiveBehavior behavior,
            long gameTick,
            int localGroupSize
    ) {
        return isApplicable(plan, gameTick, localGroupSize) && plan.allows(behavior);
    }

    public static double multiplier(
            SwarmCognitivePlan plan,
            SwarmCognitiveBehavior behavior,
            double proposedMultiplier,
            long gameTick,
            int localGroupSize
    ) {
        if (!allows(plan, behavior, gameTick, localGroupSize)
                || !Double.isFinite(proposedMultiplier)) {
            return 1.0;
        }
        return Math.max(0.70, Math.min(1.50, proposedMultiplier));
    }

    public static double adjustTaskDemand(
            SwarmCognitivePlan plan,
            double deterministicDemand,
            SwarmTaskType task,
            long gameTick,
            int localGroupSize
    ) {
        if (!allows(plan, SwarmCognitiveBehavior.TASK_ALLOCATION,
                gameTick, localGroupSize)) {
            return deterministicDemand;
        }
        return SwarmAiTaskDemandPolicy.apply(deterministicDemand, plan.mode(), task);
    }

    public static SwarmRole adjustRole(
            SwarmCognitivePlan plan,
            SwarmAgentArchetype archetype,
            SwarmRole deterministicRole,
            int stableSlot,
            SwarmLocalComposition composition,
            long gameTick,
            int localGroupSize
    ) {
        if (!allows(plan, SwarmCognitiveBehavior.ROLE_SELECTION,
                gameTick, localGroupSize)) {
            return deterministicRole == null ? SwarmRole.CHASER : deterministicRole;
        }
        return SwarmAiRoleBiasPolicy.apply(
                plan.mode(), archetype, deterministicRole, stableSlot, composition
        );
    }

    private SwarmCognitiveDirector() {}
}
