package dev.swarmmobs.playerhunter;

import java.util.UUID;

/**
 * Deterministic, bounded combat choices for the Player Hunter.
 *
 * Context describes the hunter's current resources and geometry. Threat
 * describes only the target's currently observable movement and held items.
 * Keeping the policy pure makes its decisions straightforward to unit-test.
 */
public final class PlayerHunterTacticsPolicy {
    public enum Form { STANDARD, CROUCHED, CRAWLING, SLIM, SWIMMING }
    public enum Weapon { SWORD, AXE, BOW, CROSSBOW, TRIDENT, MACE }
    public enum Utility {
        NONE, WATER_BUCKET, HEALING_POTION, GOLDEN_APPLE, ENDER_PEARL, LAVA_BUCKET, SPLASH_POTION, THROW_TRIDENT
    }

    public record Context(
            double distance,
            double healthRatio,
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
            boolean safeLavaTrap,
            boolean groupLeader
    ) {}

    /** Observable combat cues; no hidden inventory or future-state assumptions. */
    public record Threat(
            boolean sprinting,
            boolean retreating,
            boolean strafing,
            boolean airborne,
            boolean aimingAtHunter,
            boolean hasShield,
            boolean usingRangedWeapon,
            boolean inWater
    ) {
        public static Threat neutral() {
            return new Threat(false, false, false, false, false, false, false, false);
        }
    }

    public record Decision(
            Form form,
            Weapon weapon,
            Utility utility,
            boolean raiseShield,
            boolean rallyAllies
    ) {}

    public enum Maneuver { PRESS, FLANK, RETREAT }
    public record Loadout(boolean crossbow, boolean trident, boolean mace,
                          boolean goldenApple, boolean totem, boolean throwableTrident) {
        public Loadout(boolean crossbow, boolean trident, boolean mace,
                       boolean goldenApple, boolean totem) {
            this(crossbow, trident, mace, goldenApple, totem, false);
        }
    }
    public record Plan(Decision decision, Maneuver maneuver, boolean equipTotem) {}

    /** Higher-order decisions stay separate from the baseline policy. */
    public static Plan chooseAdvanced(Context context, Threat threat, Loadout loadout) {
        Decision base = choose(context, threat);
        if (context == null || loadout == null) return new Plan(base, Maneuver.PRESS, false);
        double distance = context.distance();
        double health = context.healthRatio();
        boolean visible = context.lineOfSight();
        Threat observed = visible && threat != null ? threat : Threat.neutral();
        Weapon weapon = base.weapon();
        if (visible && loadout.crossbow() && distance >= 8.0 && distance <= 24.0
                && (!context.hasBow() || (!observed.strafing() && !observed.retreating()))) {
            weapon = Weapon.CROSSBOW;
        } else if (loadout.trident() && (context.inWater()
                || (!context.hasSword() && !context.hasAxe() && distance < 8.0))) {
            weapon = Weapon.TRIDENT;
        } else if (loadout.mace() && distance <= 3.5
                && (!context.targetBlocking() || !context.hasAxe()) && !observed.hasShield()) {
            weapon = Weapon.MACE;
        } else if (!context.hasSword() && !context.hasAxe() && !context.hasBow()) {
            if (loadout.trident()) weapon = Weapon.TRIDENT;
            else if (loadout.mace()) weapon = Weapon.MACE;
            else if (loadout.crossbow()) weapon = Weapon.CROSSBOW;
        }
        Utility utility = base.utility();
        if (loadout.goldenApple() && health <= 0.48
                && utility != Utility.WATER_BUCKET && utility != Utility.HEALING_POTION) {
            utility = Utility.GOLDEN_APPLE;
        }
        if (loadout.throwableTrident() && visible && health > 0.48
                && distance >= 6.0 && distance <= 16.0
                && (context.inWater() || (!context.hasBow() && !loadout.crossbow()))
                && (utility == Utility.NONE || utility == Utility.SPLASH_POTION)) {
            utility = Utility.THROW_TRIDENT;
        }
        boolean retreat = visible && health <= 0.30 && distance <= 8.0
                && !context.inWater();
        boolean flank = visible && !retreat && distance >= 3.0 && distance <= 7.0
                && (context.targetBlocking() || observed.hasShield()) && !context.inWater();
        boolean totem = loadout.totem() && health <= 0.35;
        boolean ranged = weapon == Weapon.BOW || weapon == Weapon.CROSSBOW;
        return new Plan(new Decision(base.form(), weapon, utility,
                base.raiseShield() && !ranged && !totem, base.rallyAllies()),
                retreat ? Maneuver.RETREAT : flank ? Maneuver.FLANK : Maneuver.PRESS, totem);
    }

    public static Decision choose(Context context) {
        return choose(context, Threat.neutral());
    }

    public static Decision choose(Context context, Threat threat) {
        if (context == null) {
            return new Decision(Form.STANDARD, Weapon.SWORD, Utility.NONE, false, false);
        }
        if (threat == null || !context.lineOfSight()) threat = Threat.neutral();

        double distance = Double.isFinite(context.distance())
                ? Math.max(0.0, context.distance()) : Double.POSITIVE_INFINITY;
        double health = Double.isFinite(context.healthRatio())
                ? Math.max(0.0, Math.min(1.0, context.healthRatio())) : 1.0;

        Form form = context.inWater() ? Form.SWIMMING
                : context.lowClearance() ? Form.CRAWLING
                : context.narrowPassage() ? Form.SLIM
                : context.targetBlocking() && distance <= 3.5
                    ? Form.CROUCHED : Form.STANDARD;

        boolean shieldThreat = context.lineOfSight() && (context.targetBlocking() || threat.hasShield());
        Weapon weapon;
        if (shieldThreat && distance <= 5.0 && context.hasAxe()) {
            weapon = Weapon.AXE;
        } else if (context.hasBow() && context.lineOfSight()
                && (distance >= 8.0
                    || (distance >= 5.5 && (threat.retreating()
                        || threat.strafing() || threat.airborne())))) {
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
        } else if (context.lineOfSight() && distance >= 6.0 && distance <= 16.0
                && (context.targetHighGround() || threat.retreating())
                && context.hasEnderPearl()) {
            utility = Utility.ENDER_PEARL;
        } else if (context.lineOfSight() && context.safeLavaTrap() && !threat.inWater()
                && distance >= 2.0 && distance <= 5.0 && context.hasLavaBucket()) {
            utility = Utility.LAVA_BUCKET;
        } else if (context.lineOfSight() && distance >= 4.0 && distance <= 12.0
                && context.hasSplashPotion()) {
            utility = Utility.SPLASH_POTION;
        }

        boolean rangedThreat = (context.targetRanged() || threat.usingRangedWeapon())
                && threat.aimingAtHunter();
        boolean rushingThreat = threat.sprinting() && distance <= 5.5;
        boolean shieldWindow = distance > 2.6 && distance <= 9.0;
        boolean raiseShield = context.lineOfSight() && context.hasShield() && context.targetArmed()
                && shieldWindow && !context.inWater()
                && (rangedThreat || rushingThreat)
                && weapon != Weapon.BOW;

        return new Decision(form, weapon, utility, raiseShield, context.groupLeader());
    }

    /**
     * Bounded per-opponent movement evidence. Debounces transient direction changes,
     * discards stale or invisible observations, and never shares enemy state across targets.
     */
    public static final class EngagementMemory {
        private UUID target;
        private long lastSeen = Long.MIN_VALUE;
        private int retreatEvidence;
        private int strafeEvidence;
        private long retreatUntil;

        public Threat observe(UUID id, long tick, boolean visible, Threat raw) {
            if (id == null || !visible || raw == null) {
                clear();
                return Threat.neutral();
            }
            if (!id.equals(target) || tick < lastSeen || tick - lastSeen > 24) {
                clear();
                target = id;
            }
            lastSeen = tick;
            retreatEvidence = updateEvidence(retreatEvidence, raw.retreating());
            strafeEvidence = updateEvidence(strafeEvidence, raw.strafing());
            return new Threat(raw.sprinting(), retreatEvidence >= 2, strafeEvidence >= 2,
                    raw.airborne(), raw.aimingAtHunter(), raw.hasShield(),
                    raw.usingRangedWeapon(), raw.inWater());
        }

        private static int updateEvidence(int score, boolean observed) {
            return Math.max(0, Math.min(3, score + (observed ? 1 : -1)));
        }

        public Maneuver stabilizeManeuver(Maneuver proposed, boolean visible,
                                           double health, double distance, long tick) {
            if (!visible || health >= 0.45 || distance > 10.0) {
                retreatUntil = 0;
                return proposed;
            }
            if (proposed == Maneuver.RETREAT) {
                retreatUntil = tick + 24;
                return proposed;
            }
            return tick < retreatUntil ? Maneuver.RETREAT : proposed;
        }

        public void clear() {
            target = null;
            lastSeen = Long.MIN_VALUE;
            retreatEvidence = strafeEvidence = 0;
            retreatUntil = 0;
        }
    }

    public static boolean canChangeWeapon(long now, long ready, boolean depleted, boolean drawing) {
        return !drawing && (depleted || now >= ready);
    }

    private PlayerHunterTacticsPolicy() {}
}
