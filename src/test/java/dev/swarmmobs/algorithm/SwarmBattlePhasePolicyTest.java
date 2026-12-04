package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmAgentArchetype;
import dev.swarmmobs.algorithm.SwarmTacticalDoctrinePolicy.Doctrine;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SwarmBattlePhasePolicyTest {
    private static SwarmTacticalDoctrinePolicy.Decision doctrine(Doctrine doctrine) {
        return new SwarmTacticalDoctrinePolicy.Decision(doctrine, 4);
    }

    @Test
    void candidateMapsLocalEngagementAndDoctrineToBattlePhase() {
        assertEquals(SwarmBattlePhasePolicy.Phase.FULL_COMBINED_ARMS,
                SwarmBattlePhasePolicy.candidate(
                        SwarmEngagementPolicy.Mode.COMBAT,
                        doctrine(Doctrine.FULL_COMBINED_ARMS), false));
        assertEquals(SwarmBattlePhasePolicy.Phase.SEARCH,
                SwarmBattlePhasePolicy.candidate(
                        SwarmEngagementPolicy.Mode.COMBAT,
                        doctrine(Doctrine.FULL_COMBINED_ARMS), true));
        assertEquals(SwarmBattlePhasePolicy.Phase.RECOVERY,
                SwarmBattlePhasePolicy.candidate(
                        SwarmEngagementPolicy.Mode.RECOVERY,
                        doctrine(Doctrine.PINCER), false));
    }

    @Test
    void firstPhaseIsAcceptedImmediately() {
        var result = SwarmBattlePhasePolicy.update(
                SwarmBattlePhasePolicy.State.empty(),
                SwarmBattlePhasePolicy.Phase.APPROACH, 100L, 20);
        assertTrue(result.switched());
        assertEquals(SwarmBattlePhasePolicy.Phase.APPROACH, result.phase());
    }

    @Test
    void doctrineTransitionMustRemainStableForTheHoldWindow() {
        var initial = SwarmBattlePhasePolicy.update(
                SwarmBattlePhasePolicy.State.empty(),
                SwarmBattlePhasePolicy.Phase.APPROACH, 100L, 20);
        var pending = SwarmBattlePhasePolicy.update(
                initial.state(), SwarmBattlePhasePolicy.Phase.PINCER, 101L, 20);
        assertFalse(pending.switched());
        assertEquals(SwarmBattlePhasePolicy.Phase.APPROACH, pending.phase());

        var stillPending = SwarmBattlePhasePolicy.update(
                pending.state(), SwarmBattlePhasePolicy.Phase.PINCER, 120L, 20);
        assertFalse(stillPending.switched());

        var accepted = SwarmBattlePhasePolicy.update(
                stillPending.state(), SwarmBattlePhasePolicy.Phase.PINCER, 121L, 20);
        assertTrue(accepted.switched());
        assertEquals(SwarmBattlePhasePolicy.Phase.PINCER, accepted.phase());
    }

    @Test
    void returningToActivePhaseCancelsPendingTransition() {
        var initial = SwarmBattlePhasePolicy.update(
                SwarmBattlePhasePolicy.State.empty(),
                SwarmBattlePhasePolicy.Phase.APPROACH, 100L, 20);
        var pending = SwarmBattlePhasePolicy.update(
                initial.state(), SwarmBattlePhasePolicy.Phase.BREACH, 101L, 20);
        var stable = SwarmBattlePhasePolicy.update(
                pending.state(), SwarmBattlePhasePolicy.Phase.APPROACH, 105L, 20);

        assertEquals(SwarmBattlePhasePolicy.Phase.APPROACH, stable.phase());
        assertNull(stable.state().pendingPhase());
    }

    @Test
    void safetyAndSearchTransitionsBypassDoctrineHold() {
        var initial = SwarmBattlePhasePolicy.update(
                SwarmBattlePhasePolicy.State.empty(),
                SwarmBattlePhasePolicy.Phase.FULL_COMBINED_ARMS, 100L, 40);
        var recovery = SwarmBattlePhasePolicy.update(
                initial.state(), SwarmBattlePhasePolicy.Phase.RECOVERY, 101L, 40);
        assertTrue(recovery.switched());
        assertEquals(SwarmBattlePhasePolicy.Phase.RECOVERY, recovery.phase());

        var search = SwarmBattlePhasePolicy.update(
                initial.state(), SwarmBattlePhasePolicy.Phase.SEARCH, 102L, 40);
        assertTrue(search.switched());
        assertEquals(SwarmBattlePhasePolicy.Phase.SEARCH, search.phase());
    }

    @Test
    void phaseSpacingPreservesRoleSpecificCombinedArmsGeometry() {
        assertTrue(SwarmBattlePhasePolicy.formationRadiusMultiplier(
                SwarmBattlePhasePolicy.Phase.PINCER, SwarmAgentArchetype.FLANKER) > 1.0);
        assertTrue(SwarmBattlePhasePolicy.formationRadiusMultiplier(
                SwarmBattlePhasePolicy.Phase.BREACH, SwarmAgentArchetype.BREACHER) < 1.0);
        assertEquals(1.0, SwarmBattlePhasePolicy.formationRadiusMultiplier(
                SwarmBattlePhasePolicy.Phase.RECOVERY, SwarmAgentArchetype.ASSAULT), 1.0e-9);
    }
}
