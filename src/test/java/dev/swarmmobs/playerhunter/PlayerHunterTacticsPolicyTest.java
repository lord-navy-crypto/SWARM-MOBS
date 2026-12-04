package dev.swarmmobs.playerhunter;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class PlayerHunterTacticsPolicyTest {
    @Test
    void axeCountersShieldAndHunterCanRaiseItsOwnShield() {
        var d = PlayerHunterTacticsPolicy.choose(c(3,1,true,true,false,false,false,false,false,false,false,true,true,true,true,true,false,false,false,false,false,false,true));
        assertEquals(PlayerHunterTacticsPolicy.Weapon.AXE,d.weapon());
        assertEquals(PlayerHunterTacticsPolicy.Form.CROUCHED,d.form());
        assertTrue(d.raiseShield());
        assertTrue(d.rallyAllies());
    }
    @Test
    void bowAtRangeAndShieldWhenClosingAgainstRangedPlayer() {
        var far = PlayerHunterTacticsPolicy.choose(c(12,1,false,true,true,false,false,false,false,false,false,true,true,true,true,true,false,true,false,false,false,false,false));
        var close = PlayerHunterTacticsPolicy.choose(c(6,1,false,true,true,false,false,false,false,false,false,true,true,true,true,true,false,false,false,false,false,false,false));
        assertEquals(PlayerHunterTacticsPolicy.Weapon.BOW,far.weapon());
        assertFalse(far.raiseShield());
        assertTrue(close.raiseShield());
    }
    @Test
    void choosesCrawlFormForLowClearance() {
        var d = PlayerHunterTacticsPolicy.choose(c(5,1,false,false,false,false,false,true,false,false,false,true,true,true,false,false,false,false,false,false,false,false,false));
        assertEquals(PlayerHunterTacticsPolicy.Form.CRAWLING,d.form());
    }
    @Test
    void waterBucketHasPriorityDuringFireOrFallEmergency() {
        var d = PlayerHunterTacticsPolicy.choose(c(4,.2,false,false,false,false,false,false,false,true,true,true,true,true,false,false,true,true,true,true,true,true,false));
        assertEquals(PlayerHunterTacticsPolicy.Utility.WATER_BUCKET,d.utility());
    }
    @Test
    void healingPrecedesOffensiveUtilitiesAtLowHealth() {
        var d = PlayerHunterTacticsPolicy.choose(c(7,.2,false,true,false,false,false,false,false,false,false,true,true,true,true,true,true,true,true,true,true,true,false));
        assertEquals(PlayerHunterTacticsPolicy.Utility.HEALING_POTION,d.utility());
    }
    @Test
    void pearlAndContainedLavaHaveDifferentTacticalGates() {
        var pearl = PlayerHunterTacticsPolicy.choose(c(10,1,false,false,false,true,false,false,false,false,false,true,true,true,true,false,false,true,true,true,true,true,true));
        var lava = PlayerHunterTacticsPolicy.choose(c(3,1,false,false,false,false,false,false,false,false,false,true,true,true,false,false,false,false,false,false,true,true,true));
        assertEquals(PlayerHunterTacticsPolicy.Utility.ENDER_PEARL,pearl.utility());
        assertEquals(PlayerHunterTacticsPolicy.Utility.LAVA_BUCKET,lava.utility());
    }
    private static PlayerHunterTacticsPolicy.Context c(
            double distance,double health,boolean targetBlocking,boolean targetArmed,boolean targetRanged,
            boolean targetHighGround,boolean inWater,boolean lowClearance,boolean narrowPassage,
            boolean burning,boolean fallDanger,boolean lineOfSight,boolean hasSword,boolean hasAxe,
            boolean hasBow,boolean hasShield,boolean hasHealingPotion,boolean hasSplashPotion,
            boolean hasEnderPearl,boolean hasWaterBucket,boolean hasLavaBucket,boolean safeLavaTrap,
            boolean groupLeader) {
        return new PlayerHunterTacticsPolicy.Context(distance,health,targetBlocking,targetArmed,targetRanged,
                targetHighGround,inWater,lowClearance,narrowPassage,burning,fallDanger,lineOfSight,
                hasSword,hasAxe,hasBow,hasShield,hasHealingPotion,hasSplashPotion,hasEnderPearl,
                hasWaterBucket,hasLavaBucket,safeLavaTrap,groupLeader);
    }
}
