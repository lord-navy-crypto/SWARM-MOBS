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
