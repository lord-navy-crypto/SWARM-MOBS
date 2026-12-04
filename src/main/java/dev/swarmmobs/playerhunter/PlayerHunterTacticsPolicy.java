package dev.swarmmobs.playerhunter;

public final class PlayerHunterTacticsPolicy {
    public enum Form { STANDARD, CROUCHED, CRAWLING, SLIM, SWIMMING }
    public enum Weapon { SWORD, AXE, BOW }
    public enum Utility { NONE, WATER_BUCKET, HEALING_POTION, ENDER_PEARL, LAVA_BUCKET, SPLASH_POTION }

    public record Context(
            double distance, double healthRatio,
            boolean targetBlocking, boolean targetArmed, boolean targetRanged,
            boolean targetHighGround, boolean inWater, boolean lowClearance,
            boolean narrowPassage, boolean burning, boolean fallDanger,
            boolean lineOfSight, boolean hasSword, boolean hasAxe, boolean hasBow,
            boolean hasShield, boolean hasHealingPotion, boolean hasSplashPotion,
            boolean hasEnderPearl, boolean hasWaterBucket, boolean hasLavaBucket,
            boolean safeLavaTrap, boolean groupLeader
    ) {}

    public record Decision(Form form, Weapon weapon, Utility utility,
            boolean raiseShield, boolean rallyAllies) {}

    public static Decision choose(Context context) {
        if (context == null) {
            return new Decision(Form.STANDARD, Weapon.SWORD, Utility.NONE, false, false);
        }
        double distance = Double.isFinite(context.distance())
                ? Math.max(0.0, context.distance()) : Double.POSITIVE_INFINITY;
        double health = Double.isFinite(context.healthRatio())
                ? Math.max(0.0, Math.min(1.0, context.healthRatio())) : 1.0;

        Form form = context.inWater() ? Form.SWIMMING
                : context.lowClearance() ? Form.CRAWLING
                : context.narrowPassage() ? Form.SLIM
                : context.targetBlocking() && distance <= 3.5
                    ? Form.CROUCHED : Form.STANDARD;

        Weapon weapon;
        if (context.targetBlocking() && distance <= 4.5 && context.hasAxe()) {
            weapon = Weapon.AXE;
        } else if (distance >= 8.0 && context.lineOfSight() && context.hasBow()) {
            weapon = Weapon.BOW;
        } else if (context.hasSword()) {
            weapon = Weapon.SWORD;
        } else if (context.hasAxe()) {
            weapon = Weapon.AXE;
        } else {
            weapon = context.hasBow() ? Weapon.BOW : Weapon.SWORD;
        }

        Utility utility = Utility.NONE;
        if ((context.burning() || context.fallDanger()) && context.hasWaterBucket()) {
            utility = Utility.WATER_BUCKET;
        } else if (health <= 0.34 && context.hasHealingPotion()) {
            utility = Utility.HEALING_POTION;
        } else if (context.targetHighGround() && distance >= 6.0 && distance <= 18.0
                && context.hasEnderPearl()) {
            utility = Utility.ENDER_PEARL;
        } else if (context.safeLavaTrap() && distance >= 2.0 && distance <= 5.0
                && context.hasLavaBucket()) {
            utility = Utility.LAVA_BUCKET;
        } else if (context.lineOfSight() && distance >= 4.0 && distance <= 12.0
                && context.hasSplashPotion()) {
            utility = Utility.SPLASH_POTION;
        }

        boolean shieldRange = context.targetRanged()
                ? distance > 2.6 && distance <= 8.0
                : distance > 2.6 && distance <= 6.0;
        boolean raiseShield = context.hasShield() && context.targetArmed()
                && shieldRange && !context.inWater();
        return new Decision(form, weapon, utility, raiseShield, context.groupLeader());
    }

    private PlayerHunterTacticsPolicy() {}
}
