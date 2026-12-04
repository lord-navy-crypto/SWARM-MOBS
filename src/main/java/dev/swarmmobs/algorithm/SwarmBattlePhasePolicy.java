package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmAgentArchetype;

/**
 * Time-stabilized combat doctrine phases derived only from a mob's local,
 * same-target squad snapshot. This coordinates spacing; it never issues
 * attacks, changes targets, or bypasses vanilla navigation.
 */
public final class SwarmBattlePhasePolicy {
    public enum Phase {
        WORK,
        ALERT,
        SEARCH,
        APPROACH,
        SCREEN,
        PINCER,
        BREACH,
        FULL_COMBINED_ARMS,
        RECOVERY
    }

    public record State(Phase activePhase, Phase pendingPhase, long pendingSinceTick) {
        public static State empty() {
            return new State(null, null, Long.MIN_VALUE);
        }
    }

    public record Result(State state, Phase phase, boolean switched) {}

    public static Phase candidate(
            SwarmEngagementPolicy.Mode engagementMode,
            SwarmTacticalDoctrinePolicy.Decision doctrine,
            boolean searchMode
    ) {
        if (searchMode) {
            return Phase.SEARCH;
        }
        if (engagementMode == null) {
            return Phase.APPROACH;
        }

        return switch (engagementMode) {
            case WORK -> Phase.WORK;
            case ALERT -> Phase.ALERT;
            case RECOVERY -> Phase.RECOVERY;
            case COMBAT -> fromDoctrine(doctrine);
        };
    }

    public static Result update(State current, Phase candidate, long now, int holdTicks) {
        State state = current == null ? State.empty() : current;
        if (candidate == null || now < 0) {
            return new Result(state, state.activePhase(), false);
        }

        if (state.activePhase() == null) {
            State next = new State(candidate, null, Long.MIN_VALUE);
            return new Result(next, candidate, true);
        }

        if (candidate == state.activePhase()) {
            State next = new State(state.activePhase(), null, Long.MIN_VALUE);
            return new Result(next, next.activePhase(), false);
        }

        // Loss of combat context must never be delayed by a doctrine hold.
        if (isImmediate(candidate) || holdTicks <= 0) {
            State next = new State(candidate, null, Long.MIN_VALUE);
            return new Result(next, candidate, true);
        }

        if (state.pendingPhase() != candidate
                || state.pendingSinceTick() == Long.MIN_VALUE
                || now < state.pendingSinceTick()) {
            State next = new State(state.activePhase(), candidate, now);
            return new Result(next, next.activePhase(), false);
        }

        if (now - state.pendingSinceTick() >= holdTicks) {
            State next = new State(candidate, null, Long.MIN_VALUE);
            return new Result(next, candidate, true);
        }

        return new Result(state, state.activePhase(), false);
    }

    public static double formationRadiusMultiplier(Phase phase, SwarmAgentArchetype archetype) {
        if (phase == null || archetype == null) {
            return 1.0;
        }
        return switch (phase) {
            case FULL_COMBINED_ARMS -> switch (archetype) {
                case ASSAULT -> 0.94;
                case RANGED_SUPPORT -> 1.22;
                case FLANKER -> 1.30;
                case BREACHER -> 0.88;
            };
            case BREACH -> switch (archetype) {
                case ASSAULT -> 1.0;
                case RANGED_SUPPORT -> 1.25;
                case FLANKER -> 1.10;
                case BREACHER -> 0.88;
            };
            case PINCER -> switch (archetype) {
                case ASSAULT -> 0.96;
                case RANGED_SUPPORT -> 1.12;
                case FLANKER -> 1.28;
                case BREACHER -> 1.0;
            };
            case SCREEN -> switch (archetype) {
                case ASSAULT -> 0.96;
                case RANGED_SUPPORT -> 1.22;
                case FLANKER, BREACHER -> 1.0;
            };
            case WORK, ALERT, SEARCH, APPROACH, RECOVERY -> 1.0;
        };
    }

    private static Phase fromDoctrine(SwarmTacticalDoctrinePolicy.Decision doctrine) {
        if (doctrine == null || doctrine.doctrine() == null) {
            return Phase.APPROACH;
        }
        return switch (doctrine.doctrine()) {
            case STANDARD -> Phase.APPROACH;
            case SEARCH_GRID -> Phase.SEARCH;
            case RANGED_SCREEN -> Phase.SCREEN;
            case PINCER -> Phase.PINCER;
            case BREACH_SUPPORT -> Phase.BREACH;
            case FULL_COMBINED_ARMS -> Phase.FULL_COMBINED_ARMS;
        };
    }

    private static boolean isImmediate(Phase phase) {
        return phase == Phase.WORK
                || phase == Phase.ALERT
                || phase == Phase.SEARCH
                || phase == Phase.RECOVERY;
    }

    private SwarmBattlePhasePolicy() {}
}
