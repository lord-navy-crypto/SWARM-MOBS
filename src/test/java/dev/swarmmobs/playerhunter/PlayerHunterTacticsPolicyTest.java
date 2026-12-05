package dev.swarmmobs.playerhunter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class PlayerHunterTacticsPolicyTest {
    @Test
    void axeCountersBlockingPlayerAndHunterCanRaiseItsOwnShield() {
        var context = context(3.0, 1.0,
                true, true, false, false, false,
                false, false, false, false, true,
                true, true, false, true, false, false, false,
                false, false, false);
        var threat = new PlayerHunterTacticsPolicy.Threat(
                true, false, false, false, false, false, false, false);

        var decision = PlayerHunterTacticsPolicy.choose(context, threat);
        assertEquals(PlayerHunterTacticsPolicy.Weapon.AXE, decision.weapon());
        assertEquals(PlayerHunterTacticsPolicy.Form.CROUCHED, decision.form());
        assertTrue(decision.raiseShield());
        assertTrue(decision.rallyAllies());
    }

    @Test
    void switchesToBowAgainstRetreatingOrStrafingTargetsAtMidRange() {
        var context = context(6.5, 1.0,
                false, true, false, false, false,
                false, false, false, false, true,
                true, true, true, false, false, false, false,
                false, false, false);

        var retreating = PlayerHunterTacticsPolicy.choose(context,
                new PlayerHunterTacticsPolicy.Threat(
                        false, true, false, false, false, false, false, false));
        var strafing = PlayerHunterTacticsPolicy.choose(context,
                new PlayerHunterTacticsPolicy.Threat(
                        false, false, true, false, false, false, false, false));

        assertEquals(PlayerHunterTacticsPolicy.Weapon.BOW, retreating.weapon());
        assertEquals(PlayerHunterTacticsPolicy.Weapon.BOW, strafing.weapon());
    }

    @Test
    void doesNotWasteShieldAgainstAnUnfocusedRangedPlayer() {
        var context = context(6.0, 1.0,
                false, true, true, false, false,
                false, false, false, false, true,
                true, true, false, true, false, false, false,
                false, false, false);

        var notAiming = PlayerHunterTacticsPolicy.choose(context,
                new PlayerHunterTacticsPolicy.Threat(
                        false, false, false, false, false, false, true, false));
        var aiming = PlayerHunterTacticsPolicy.choose(context,
                new PlayerHunterTacticsPolicy.Threat(
                        false, false, false, false, true, false, true, false));

        assertFalse(notAiming.raiseShield());
        assertTrue(aiming.raiseShield());
    }

    @Test
    void shieldCarrierIsCounteredBeforeItStartsBlocking() {
        var context = context(4.0, 1.0,
                false, true, false, false, false,
                false, false, false, false, true,
                true, true, false, false, false, false, false,
                false, false, false);
        var threat = new PlayerHunterTacticsPolicy.Threat(
                false, false, false, false, false, true, false, false);

        assertEquals(PlayerHunterTacticsPolicy.Weapon.AXE,
                PlayerHunterTacticsPolicy.choose(context, threat).weapon());
    }
    @Test
    void sprintingMeleeThreatTriggersShield() {
        var context = context(4.5, 1.0,
                false, true, false, false, false,
                false, false, false, false, true,
                true, false, false, true, false, false, false,
                false, false, false);
        var threat = new PlayerHunterTacticsPolicy.Threat(
                true, false, false, false, false, false, false, false);

        assertTrue(PlayerHunterTacticsPolicy.choose(context, threat).raiseShield());
    }

    @Test
    void choosesCrawlFormForLowClearance() {
        var context = context(5.0, 1.0,
                false, false, false, false, false,
                true, false, false, false, true,
                true, true, false, false, false, false, false,
                false, false, false);

        assertEquals(PlayerHunterTacticsPolicy.Form.CRAWLING,
                PlayerHunterTacticsPolicy.choose(context).form());
    }

    @Test
    void waterBucketHasPriorityDuringFireOrFallEmergency() {
        var context = context(4.0, 0.2,
                false, false, false, false, false,
                false, false, true, true, true,
                true, true, false, false, true, true, true,
                true, true, false);

        assertEquals(PlayerHunterTacticsPolicy.Utility.WATER_BUCKET,
                PlayerHunterTacticsPolicy.choose(context).utility());
    }

    @Test
    void healingPrecedesOffensiveUtilitiesAtLowHealth() {
        var context = context(7.0, 0.2,
                false, true, false, false, false,
                false, false, false, false, true,
                true, true, true, true, true, true, true,
                false, true, true);

        assertEquals(PlayerHunterTacticsPolicy.Utility.HEALING_POTION,
                PlayerHunterTacticsPolicy.choose(context).utility());
    }

    @Test
    void retreatingTargetCanTriggerPearlFlank() {
        var context = context(10.0, 1.0,
                false, false, false, false, false,
                false, false, false, false, true,
                false, false, true, false, false, false, true,
                false, false, false);
        var threat = new PlayerHunterTacticsPolicy.Threat(
                false, true, false, false, false, false, false, false);

        assertEquals(PlayerHunterTacticsPolicy.Utility.ENDER_PEARL,
                PlayerHunterTacticsPolicy.choose(context, threat).utility());
    }

    @Test
    void lavaIsNeverChosenWhenTargetIsInWater() {
        var context = context(3.0, 1.0,
                false, false, false, false, false,
                false, false, false, false, true,
                false, false, false, false, false, false, false,
                false, true, true);
        var threat = new PlayerHunterTacticsPolicy.Threat(
                false, false, false, false, false, false, false, true);

        assertNotEquals(PlayerHunterTacticsPolicy.Utility.LAVA_BUCKET,
                PlayerHunterTacticsPolicy.choose(context, threat).utility());
    }

    @Test
    void advancedLoadoutSelectsCrossbowForStationaryDistantTarget() {
        var c = context(14, 0.9, false, true, false, false, false,
                false, false, false, false, true,
                true, true, true, true, false, false, false, false, false, false);
        var plan = PlayerHunterTacticsPolicy.chooseAdvanced(c,
                PlayerHunterTacticsPolicy.Threat.neutral(),
                new PlayerHunterTacticsPolicy.Loadout(true, false, false, false, false));
        assertEquals(PlayerHunterTacticsPolicy.Weapon.CROSSBOW, plan.decision().weapon());
    }

    @Test
    void bowRemainsPreferredAgainstEvasiveOpponent() {
        var c = context(12, 0.9, false, true, false, false, false,
                false, false, false, false, true,
                true, true, true, true, false, false, false, false, false, false);
        var plan = PlayerHunterTacticsPolicy.chooseAdvanced(c,
                new PlayerHunterTacticsPolicy.Threat(false, true, true, false, false, false, false, false),
                new PlayerHunterTacticsPolicy.Loadout(true, false, false, false, false));
        assertEquals(PlayerHunterTacticsPolicy.Weapon.BOW, plan.decision().weapon());
    }

    @Test
    void lowHealthUsesAppleTotemAndRetreatRatherThanOffensiveUtility() {
        var c = context(5, 0.25, false, true, true, false, false,
                false, false, false, false, true,
                true, true, false, true, false, true, true, false, true, true);
        var plan = PlayerHunterTacticsPolicy.chooseAdvanced(c,
                new PlayerHunterTacticsPolicy.Threat(true, false, false, false, true, false, true, false),
                new PlayerHunterTacticsPolicy.Loadout(false, false, false, true, true));
        assertEquals(PlayerHunterTacticsPolicy.Utility.GOLDEN_APPLE, plan.decision().utility());
        assertEquals(PlayerHunterTacticsPolicy.Maneuver.RETREAT, plan.maneuver());
        assertTrue(plan.equipTotem());
        assertFalse(plan.decision().raiseShield());
    }

    @Test
    void shieldCounterFlanksButDoesNotReplaceAxeWithMace() {
        var c = context(3.3, 0.9, true, true, false, false, false,
                false, false, false, false, true,
                true, true, true, true, false, false, false, false, false, false);
        var plan = PlayerHunterTacticsPolicy.chooseAdvanced(c,
                new PlayerHunterTacticsPolicy.Threat(false, false, false, false, false, true, false, false),
                new PlayerHunterTacticsPolicy.Loadout(true, true, true, false, false));
        assertEquals(PlayerHunterTacticsPolicy.Weapon.AXE, plan.decision().weapon());
        assertEquals(PlayerHunterTacticsPolicy.Maneuver.FLANK, plan.maneuver());
    }

    @Test
    void invisibleOpponentCannotTriggerShieldFlankOrOffensiveUtility() {
        var c = context(5, 0.9, true, true, true, true, false,
                false, false, false, false, false,
                true, true, true, true, false, true, true, false, true, true);
        var plan = PlayerHunterTacticsPolicy.chooseAdvanced(c,
                new PlayerHunterTacticsPolicy.Threat(true, true, true, true, true, true, true, false),
                new PlayerHunterTacticsPolicy.Loadout(true, true, true, false, false));
        assertEquals(PlayerHunterTacticsPolicy.Utility.NONE, plan.decision().utility());
        assertEquals(PlayerHunterTacticsPolicy.Maneuver.PRESS, plan.maneuver());
        assertEquals(PlayerHunterTacticsPolicy.Weapon.SWORD, plan.decision().weapon());
        assertFalse(plan.decision().raiseShield());
    }

    @Test
    void underwaterHunterUsesTridentAndHealthyCloseHunterUsesMace() {
        var underwater = context(3, 1, false, true, false, false, true,
                false, false, false, false, true,
                true, true, true, true, false, false, false, false, false, false);
        var land = context(3, 1, false, true, false, false, false,
                false, false, false, false, true,
                true, true, true, true, false, false, false, false, false, false);
        var loadout = new PlayerHunterTacticsPolicy.Loadout(true, true, true, false, false);
        assertEquals(PlayerHunterTacticsPolicy.Weapon.TRIDENT,
                PlayerHunterTacticsPolicy.chooseAdvanced(underwater, null, loadout).decision().weapon());
        assertEquals(PlayerHunterTacticsPolicy.Weapon.MACE,
                PlayerHunterTacticsPolicy.chooseAdvanced(land, null, loadout).decision().weapon());
    }

    @Test
    void spareTridentIsAnOptionOnlyAtSafeVisibleRangeWithoutRangedSupply() {
        var c = context(10, 0.9, false, true, false, false, false,
                false, false, false, false, true,
                true, true, false, false, false, false, false, false, false, false);
        var spare = new PlayerHunterTacticsPolicy.Loadout(false, true, false, false, false, true);
        assertEquals(PlayerHunterTacticsPolicy.Utility.THROW_TRIDENT,
                PlayerHunterTacticsPolicy.chooseAdvanced(c, null, spare).decision().utility());
        var loaded = new PlayerHunterTacticsPolicy.Loadout(true, true, false, false, false, true);
        assertEquals(PlayerHunterTacticsPolicy.Utility.NONE,
                PlayerHunterTacticsPolicy.chooseAdvanced(c, null, loaded).decision().utility());
    }

    @Test
    void movementEvidenceDebouncesAndNeverLeaksAcrossTargetsOrWalls() {
        var memory = new PlayerHunterTacticsPolicy.EngagementMemory();
        var a = java.util.UUID.randomUUID();
        var b = java.util.UUID.randomUUID();
        var raw = new PlayerHunterTacticsPolicy.Threat(false, true, true, false, false, false, false, false);
        assertFalse(memory.observe(a, 10, true, raw).retreating());
        assertTrue(memory.observe(a, 16, true, raw).retreating());
        assertFalse(memory.observe(b, 22, true, raw).retreating());
        assertFalse(memory.observe(b, 28, false, raw).strafing());
        assertFalse(memory.observe(b, 34, true, raw).strafing());
    }

    @Test
    void retreatHysteresisExpiresAndDoesNotPersistThroughLostVisibility() {
        var memory = new PlayerHunterTacticsPolicy.EngagementMemory();
        assertEquals(PlayerHunterTacticsPolicy.Maneuver.RETREAT,
                memory.stabilizeManeuver(PlayerHunterTacticsPolicy.Maneuver.RETREAT, true, 0.2, 4, 10));
        assertEquals(PlayerHunterTacticsPolicy.Maneuver.RETREAT,
                memory.stabilizeManeuver(PlayerHunterTacticsPolicy.Maneuver.PRESS, true, 0.35, 5, 21));
        assertEquals(PlayerHunterTacticsPolicy.Maneuver.PRESS,
                memory.stabilizeManeuver(PlayerHunterTacticsPolicy.Maneuver.PRESS, false, 0.35, 5, 22));
        assertEquals(PlayerHunterTacticsPolicy.Maneuver.PRESS,
                memory.stabilizeManeuver(PlayerHunterTacticsPolicy.Maneuver.PRESS, true, 0.35, 5, 23));
    }

    private static PlayerHunterTacticsPolicy.Context context(
            double distance,
            double health,
            boolean targetBlocking,
            boolean targetArmed,
            boolean targetRanged,
            boolean targetHighGround,
            boolean inWater,
            boolean lowClearance,
            boolean narrowPassage,
            boolean burning,
            boolean fallDanger,
            boolean lineOfSight,
            boolean hasSword,
            boolean hasAxe,
            boolean hasBow,
            boolean hasShield,
            boolean hasHealingPotion,
            boolean hasSplashPotion,
            boolean hasEnderPearl,
            boolean hasWaterBucket,
            boolean hasLavaBucket,
            boolean safeLavaTrap
    ) {
        return new PlayerHunterTacticsPolicy.Context(
                distance, health, targetBlocking, targetArmed, targetRanged,
                targetHighGround, inWater, lowClearance, narrowPassage,
                burning, fallDanger, lineOfSight, hasSword, hasAxe, hasBow,
                hasShield, hasHealingPotion, hasSplashPotion, hasEnderPearl,
                hasWaterBucket, hasLavaBucket, safeLavaTrap, true);
    }
}
