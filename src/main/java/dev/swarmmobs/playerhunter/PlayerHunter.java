package dev.swarmmobs.playerhunter;

import dev.swarmmobs.agent.SwarmAgentProfiles;
import dev.swarmmobs.algorithm.TargetObservation;
import dev.swarmmobs.algorithm.TargetPredictionPolicy;
import dev.swarmmobs.algorithm.SwarmLocalEnvironmentMemory;
import dev.swarmmobs.algorithm.SwarmExperienceMemory;
import dev.swarmmobs.algorithm.SwarmTaskLeaseBoard;
import dev.swarmmobs.algorithm.SwarmPerformanceGovernorPolicy;
import dev.swarmmobs.debug.TickDurationWindow;
import dev.swarmmobs.debug.ServerTickSampler;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Decision;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Form;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Utility;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Weapon;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Threat;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Loadout;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Plan;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Maneuver;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.util.RandomSource;

import java.util.EnumSet;

/**
 * Rare elite hostile mob that uses the shared swarm-navigation
 * bridge while running its own bounded player-style combat controller.
 */
public final class PlayerHunter extends Monster implements RangedAttackMob {
    private static final int ARSENAL_SIZE = 12;
    private static final int BRAIN_INTERVAL_TICKS = 6;
    private static final int PICKUP_INTERVAL_TICKS = 20;
    private static final int COMMAND_INTERVAL_TICKS = 30;
    private static final double COMMAND_RADIUS = 20.0;
    private static final long EXPERIENCE_MACE_KEY = 0x50484D414345L;
    private static final long EXPERIENCE_FLANK_KEY = 0x5048464C414EL;
    private static final long EXPERIENCE_RETREAT_KEY = 0x504852455452L;
    // Level-local destination leases contain only cell keys and UUIDs, never entity references.
    private static final java.util.Map<Level, SwarmTaskLeaseBoard> MANEUVER_LEASES =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final EntityDataAccessor<Integer> DATA_HUNTER_FORM =
            SynchedEntityData.defineId(PlayerHunter.class, EntityDataSerializers.INT);

    private final SimpleContainer arsenal = new SimpleContainer(ARSENAL_SIZE);
    private final SwarmLocalEnvironmentMemory environmentMemory = new SwarmLocalEnvironmentMemory(48, 120);
    private final SwarmLocalEnvironmentMemory failedRouteMemory = new SwarmLocalEnvironmentMemory(24, 60);
    private final SwarmExperienceMemory experienceMemory = new SwarmExperienceMemory(24, 2400, 0.20);
    private final TickDurationWindow brainDurationWindow = new TickDurationWindow(40);
    private final SwarmPerformanceGovernorPolicy performanceGovernor = new SwarmPerformanceGovernorPolicy();
    private SwarmPerformanceGovernorPolicy.Mode performanceMode = SwarmPerformanceGovernorPolicy.Mode.NORMAL;
    private double brainP95Ms;
    private int brainSamples;
    private long nextAdaptiveFormTick;
    private boolean optionalCadenceInitialized;
    private long lastDirectObservationTick = Long.MIN_VALUE;
    private String lastDecisionReason = "no-target";
    private String lastEnvironmentState = "unknown";
    private Weapon lastSelectedWeapon = Weapon.SWORD;
    private Utility lastSelectedUtility = Utility.NONE;
    private long routeQueries, routeRejected, routeArrivals, routeInterrupted, leaseConflicts;
    private long confirmedMaceHits;
    private long failedMaceAttempts;
    private Form hunterForm = Form.STANDARD;
    private boolean groupLeader = true;
    private long nextBrainTick;
    private long nextPickupTick;
    private long nextCommandTick;
    private long nextSurvivalTick;
    private long nextOffenseTick;
    private long nextManeuverTick;
    private long nextWeaponSwitchTick;
    private long nextFlankTick;
    private int squadSlot;
    private int squadSize = 1;
    private HunterEncounterPolicy.Role encounterRole = HunterEncounterPolicy.Role.LEADER;
    private java.util.UUID encounterTarget;
    private long nextCrossbowShotTick;
    private long nextMaceStrikeTick;
    // A detached single-arrow transaction is exposed to native crossbow loading only.
    private ItemStack loadingAmmo = ItemStack.EMPTY;
    private final PlayerHunterTacticsPolicy.EngagementMemory engagement =
            new PlayerHunterTacticsPolicy.EngagementMemory();
    private Maneuver maneuver = Maneuver.PRESS;
    private BlockPos temporaryWaterPos;
    private long temporaryWaterExpiresAt = Long.MIN_VALUE;
    private BlockPos temporaryLavaPos;
    private long temporaryLavaExpiresAt = Long.MIN_VALUE;

    public PlayerHunter(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        setCanPickUpLoot(false);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 56.0)
                .add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.ATTACK_DAMAGE, 9.0)
                .add(Attributes.ARMOR, 10.0)
                .add(Attributes.ARMOR_TOUGHNESS, 2.0)
                .add(Attributes.FOLLOW_RANGE, 48.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.25);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_HUNTER_FORM, Form.STANDARD.ordinal());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_HUNTER_FORM.equals(key) && level().isClientSide) {
            hunterForm = decodeForm(entityData.get(DATA_HUNTER_FORM));
            refreshDimensions();
        }
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        // This only becomes active while the tactical controller has selected a bow.
        goalSelector.addGoal(0, new HunterManeuverGoal());
        goalSelector.addGoal(1, new RangedBowAttackGoal<>(this, 1.05, 20, 16.0F));
        goalSelector.addGoal(1, new HunterCrossbowGoal());
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, false) {
            @Override public boolean canUse() { return !prefersRangedSupport() && super.canUse(); }
            @Override public boolean canContinueToUse() { return !prefersRangedSupport() && super.canContinueToUse(); }
        });
        goalSelector.addGoal(5, new RandomStrollGoal(this, 0.8));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 12.0F));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level,
            DifficultyInstance difficulty, MobSpawnType reason, SpawnGroupData groupData) {
        boolean firstInSpawnPack = groupData == null;
        SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, groupData);
        groupLeader = firstInSpawnPack;
        initializeCombatLoadout();
        setHealth(getMaxHealth());
        return result;
    }

    @Override
    public EntityDimensions getDefaultDimensions(Pose pose) {
        Form currentForm = hunterForm;
        if (currentForm == null) return super.getDefaultDimensions(pose);
        return dimensionsForForm(currentForm);
    }

    private EntityDimensions dimensionsForForm(Form form) {
        return switch (form) {
            case CROUCHED -> EntityDimensions.scalable(0.60F, 1.50F);
            case CRAWLING, SWIMMING -> EntityDimensions.scalable(0.60F, 0.60F);
            case SLIM -> EntityDimensions.scalable(0.38F, 1.80F);
            case STANDARD -> super.getDefaultDimensions(Pose.STANDING);
        };
    }

    /**
     * Attempts a collision-safe body-form change. Expanding into a ceiling or
     * wall is refused, so a form transition cannot deliberately suffocate the mob.
     */
    public boolean trySetForm(Form next) {
        if (next == null || next == hunterForm) return true;
        EntityDimensions dimensions = dimensionsForForm(next);
        double half = dimensions.width() / 2.0;
        AABB proposed = new AABB(getX() - half, getY(), getZ() - half,
                getX() + half, getY() + dimensions.height(), getZ() + half);
        if (!level().noCollision(this, proposed)) return false;
        hunterForm = next;
        if (!level().isClientSide) entityData.set(DATA_HUNTER_FORM, next.ordinal());
        applyFormPose(next);
        refreshDimensions();
        return true;
    }

    private static Form decodeForm(int ordinal) {
        Form[] forms = Form.values();
        return ordinal >= 0 && ordinal < forms.length ? forms[ordinal] : Form.STANDARD;
    }

    private void applyFormPose(Form next) {
        setPose(switch (next) {
            case CROUCHED -> Pose.CROUCHING;
            case CRAWLING, SWIMMING -> Pose.SWIMMING;
            case STANDARD, SLIM -> Pose.STANDING;
        });
    }

    public Form getHunterForm() {
        return hunterForm;
    }

    public boolean isGroupLeader() {
        return groupLeader;
    }

    public boolean prefersRangedSupport() {
        return getMainHandItem().is(Items.BOW)
                || getMainHandItem().is(Items.CROSSBOW);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide || !isAlive()) return;

        long now = level().getGameTime();
        expireTemporaryFluids(now);
        if (isNoAi()) return;
        if (getTarget() instanceof Player player) tryDescendingMaceStrike(player);
        // Fall rescue is independent of offensive utility cooldowns.
        if (fallDistance > 4.5F) useWaterBucketForFall();

        if (now >= nextBrainTick) {
            nextBrainTick = now + BRAIN_INTERVAL_TICKS;
            long started = System.nanoTime();
            updateCombatBrain();
            long elapsed = System.nanoTime() - started;
            if (elapsed >= 0) brainDurationWindow.add(elapsed);
            if (++brainSamples % 20 == 0) {
                brainP95Ms = brainDurationWindow.snapshot().p95Ms();
                double serverP95 = ServerTickSampler.serverP95Ms(level().getServer());
                double swarmHandlerP95 = ServerTickSampler.swarmHandlerP95Ms(level().getServer());
                performanceMode = performanceGovernor.update(
                        new SwarmPerformanceGovernorPolicy.Sample(
                                serverP95, swarmHandlerP95 > 0.0 ? swarmHandlerP95 : brainP95Ms,
                                Math.max(1, squadSize), 0.0)).mode();
            }
        }
        if (!optionalCadenceInitialized) {
            optionalCadenceInitialized = true;
            nextPickupTick = now + Math.floorMod(getId(), PICKUP_INTERVAL_TICKS);
            nextCommandTick = now + Math.floorMod(getId(), COMMAND_INTERVAL_TICKS);
            nextAdaptiveFormTick = now + Math.floorMod(getId(), BRAIN_INTERVAL_TICKS);
        }
        int optionalInterval = switch (performanceMode) {
            case NORMAL -> 1;
            case CONSTRAINED -> 2;
            case CRITICAL -> 4;
        };
        if (now >= nextAdaptiveFormTick) {
            nextAdaptiveFormTick = now + (long) BRAIN_INTERVAL_TICKS * optionalInterval;
            updateAdaptiveForm();
        }
        if (now >= nextPickupTick) {
            nextPickupTick = now + (long) PICKUP_INTERVAL_TICKS * optionalInterval;
            pickUpUsefulItems();
            equipStoredArmor();
        }
        if (now >= nextCommandTick) {
            nextCommandTick = now + (long) COMMAND_INTERVAL_TICKS * optionalInterval;
            updateLeadership();
        }
    }

    private void initializeCombatLoadout() {
        RandomSource random = getRandom();
        arsenal.clearContent();

        setItemSlot(EquipmentSlot.MAINHAND,
                new ItemStack(random.nextInt(4) == 0 ? Items.IRON_AXE : Items.IRON_SWORD));
        setItemSlot(EquipmentSlot.OFFHAND,
                random.nextFloat() < 0.78F ? new ItemStack(Items.SHIELD) : ItemStack.EMPTY);

        Item[] helmets = {Items.CHAINMAIL_HELMET, Items.IRON_HELMET, Items.GOLDEN_HELMET};
        Item[] chestplates = {Items.CHAINMAIL_CHESTPLATE, Items.IRON_CHESTPLATE, Items.GOLDEN_CHESTPLATE};
        Item[] leggings = {Items.CHAINMAIL_LEGGINGS, Items.IRON_LEGGINGS, Items.GOLDEN_LEGGINGS};
        Item[] boots = {Items.CHAINMAIL_BOOTS, Items.IRON_BOOTS, Items.GOLDEN_BOOTS};

        if (random.nextFloat() < 0.72F) setItemSlot(EquipmentSlot.HEAD, new ItemStack(helmets[random.nextInt(helmets.length)]));
        if (random.nextFloat() < 0.62F) setItemSlot(EquipmentSlot.CHEST, new ItemStack(chestplates[random.nextInt(chestplates.length)]));
        if (random.nextFloat() < 0.48F) setItemSlot(EquipmentSlot.LEGS, new ItemStack(leggings[random.nextInt(leggings.length)]));
        if (random.nextFloat() < 0.68F) setItemSlot(EquipmentSlot.FEET, new ItemStack(boots[random.nextInt(boots.length)]));

        storeItem(new ItemStack(getMainHandItem().is(Items.IRON_AXE)
                ? Items.IRON_SWORD : Items.IRON_AXE));
        storeItem(new ItemStack(Items.BOW));
        if (random.nextFloat() < 0.35F) storeItem(new ItemStack(Items.CROSSBOW));
        if (random.nextFloat() < 0.18F) storeItem(new ItemStack(Items.TRIDENT));
        else if (random.nextFloat() < 0.12F) storeItem(new ItemStack(Items.MACE));
        storeItem(new ItemStack(Items.ARROW, 24));
        storeItem(PotionContents.createItemStack(Items.POTION, Potions.HEALING));
        storeItem(PotionContents.createItemStack(Items.SPLASH_POTION, Potions.SLOWNESS));
        if (random.nextFloat() < 0.62F) storeItem(new ItemStack(Items.ENDER_PEARL, 1 + random.nextInt(2)));
        if (random.nextFloat() < 0.45F) storeItem(new ItemStack(Items.WATER_BUCKET));
        if (random.nextFloat() < 0.28F) storeItem(new ItemStack(Items.LAVA_BUCKET));
        if (random.nextFloat() < 0.40F) storeItem(new ItemStack(Items.GOLDEN_APPLE));
        if (random.nextFloat() < 0.12F) storeItem(new ItemStack(Items.TOTEM_OF_UNDYING));
    }

    private void updateAdaptiveForm() {
        Player target = getTarget() instanceof Player player ? player : null;
        Vec3 direction = target == null || !hasLineOfSight(target)
                ? getLookAngle()
                : target.position().subtract(position());
        if (direction.horizontalDistanceSqr() < 1.0E-6) direction = getLookAngle();
        direction = new Vec3(direction.x, 0.0, direction.z).normalize();

        BlockPos ahead = BlockPos.containing(
                getX() + direction.x * 0.85,
                getY(),
                getZ() + direction.z * 0.85
        );
        boolean lowTunnel = level().hasChunkAt(ahead)
                && level().getBlockState(ahead).isAir()
                && level().getBlockState(ahead.above()).blocksMotion();

        boolean narrow = false;
        if (direction.horizontalDistanceSqr() > 0.0) {
            Vec3 side = new Vec3(-direction.z, 0.0, direction.x);
            BlockPos left = BlockPos.containing(ahead.getX() + side.x, ahead.getY(), ahead.getZ() + side.z);
            BlockPos right = BlockPos.containing(ahead.getX() - side.x, ahead.getY(), ahead.getZ() - side.z);
            narrow = level().hasChunkAt(left) && level().hasChunkAt(right)
                    && level().getBlockState(left).blocksMotion()
                    && level().getBlockState(right).blocksMotion();
        }

        Form desired = isInWaterOrBubble() ? Form.SWIMMING
                : lowTunnel ? Form.CRAWLING
                : narrow ? Form.SLIM
                : getTarget() instanceof Player player && hasLineOfSight(player) && player.isBlocking()
                    && distanceToSqr(player) <= 12.25 ? Form.CROUCHED
                    : Form.STANDARD;
        trySetForm(desired);
    }

    private void updateCombatBrain() {
        long now = level().getGameTime();
        double health = getHealth() / Math.max(1.0F, getMaxHealth());
        if (health <= 0.35 && hasWeapon(Items.TOTEM_OF_UNDYING)) {
            equipOffhand(Items.TOTEM_OF_UNDYING);
        } else if (health >= 0.65 && getOffhandItem().is(Items.TOTEM_OF_UNDYING)
                && findItem(Items.SHIELD) >= 0) {
            equipOffhand(Items.SHIELD);
        }
        boolean usedSurvival = false;
        if (now >= nextSurvivalTick) {
            if (isOnFire() && temporaryWaterPos == null && (findItem(Items.WATER_BUCKET) >= 0)) {
                useWaterBucketDefensively();
                nextSurvivalTick = now + 12;
                usedSurvival = true;
            }
            // A failed water placement must not delay healing.
            if (health <= 0.34 && hasHealingPotion()) {
                useHealingPotion();
                nextSurvivalTick = now + 40;
                usedSurvival = true;
            } else if (health <= 0.48 && findItem(Items.GOLDEN_APPLE) >= 0) {
                useGoldenApple();
                nextSurvivalTick = now + 80;
                usedSurvival = true;
            }
        }
        if (!(getTarget() instanceof Player target)
                || !target.isAlive() || target.isSpectator() || target.isCreative()) {
            if (isUsingItem() && getUsedItemHand() == InteractionHand.OFF_HAND) {
                stopUsingItem();
            }
            maneuver = Maneuver.PRESS;
            engagement.clear();
            resetEncounter(null);
            lastDirectObservationTick = Long.MIN_VALUE;
            lastDecisionReason = "no-valid-target";
            lastSelectedUtility = Utility.NONE;
            lastEnvironmentState = "unknown";
            return;
        }

        if (!target.getUUID().equals(encounterTarget)) {
            resetEncounter(target.getUUID());
            lastDirectObservationTick = Long.MIN_VALUE;
        }
        boolean visible = hasLineOfSight(target);
        if (!visible) {
            // Preserve vanilla target/navigation goals, but never make custom tactical
            // choices using a hidden player's live position, equipment or motion.
            engagement.clear();
            resetEncounter(target.getUUID());
            maneuver = Maneuver.PRESS;
            lastSelectedUtility = Utility.NONE;
            lastDecisionReason = "target-not-visible; custom tactics suspended";
            lastEnvironmentState = "unknown-no-direct-observation";
            if (isUsingItem() && getUsedItemHand() == InteractionHand.OFF_HAND) stopUsingItem();
            return;
        }
        double distance = distanceTo(target);
        ItemStack targetWeapon = target.getMainHandItem();
        boolean targetHasShield = target.getOffhandItem().is(Items.SHIELD)
                || target.getMainHandItem().is(Items.SHIELD);
        boolean targetArmed = !targetWeapon.isEmpty() || targetHasShield;
        boolean targetRanged = targetWeapon.getItem() instanceof BowItem
                || targetWeapon.getItem() instanceof CrossbowItem
                || targetWeapon.is(Items.TRIDENT);
        boolean safeLavaTrap = visible && mayPlaceFluids() && isSafeLavaTrapCell(target.blockPosition());
        Vec3 targetVelocity = target.getDeltaMovement();
        Vec3 targetToHunter = position().subtract(target.position()).normalize();
        double radialMotion = targetVelocity.dot(targetToHunter);
        double horizontalSpeed = targetVelocity.horizontalDistance();
        boolean retreating = radialMotion < -0.045;
        boolean strafing = horizontalSpeed > 0.08
                && Math.abs(radialMotion) < horizontalSpeed * 0.55;
        boolean aimingAtHunter = target.getLookAngle().dot(targetToHunter) > 0.62;
        ItemStack activeUse = target.getUseItem();
        boolean usingRangedWeapon = target.isUsingItem()
                && (activeUse.getItem() instanceof BowItem
                    || activeUse.getItem() instanceof CrossbowItem
                    || activeUse.is(Items.TRIDENT));

        Threat threat = new Threat(
                target.isSprinting(),
                retreating,
                strafing,
                !target.onGround(),
                aimingAtHunter,
                targetHasShield,
                usingRangedWeapon,
                target.isInWaterOrBubble()
        );

        threat = engagement.observe(target.getUUID(), now, visible, threat);
        if (visible) lastDirectObservationTick = now;
        observeLocalEnvironment(target, now);
        Plan plan = PlayerHunterTacticsPolicy.chooseAdvanced(new PlayerHunterTacticsPolicy.Context(
                distance,
                getHealth() / Math.max(1.0F, getMaxHealth()),
                visible && target.isBlocking(),
                visible && targetArmed,
                visible && targetRanged,
                visible && target.getY() > getY() + 2.0,
                isInWaterOrBubble(),
                isLowClearanceToward(target),
                isNarrowPassageToward(target),
                isOnFire(),
                fallDistance > 4.5F,
                visible,
                hasWeaponType(SwordItem.class),
                hasWeaponType(AxeItem.class),
                hasWeaponType(BowItem.class) && findArrowSlot() >= 0,
                getOffhandItem().is(Items.SHIELD) || hasWeapon(Items.SHIELD),
                hasHealingPotion(),
                findSlownessPotion() >= 0,
                (findItem(Items.ENDER_PEARL) >= 0),
                mayPlaceFluids() && (findItem(Items.WATER_BUCKET) >= 0),
                (findItem(Items.LAVA_BUCKET) >= 0),
                safeLavaTrap,
                groupLeader
        ), threat, new Loadout(
                hasUsableCrossbow(),
                hasWeaponType(TridentItem.class),
                hasWeaponType(MaceItem.class),
                findItem(Items.GOLDEN_APPLE) >= 0,
                hasWeapon(Items.TOTEM_OF_UNDYING), findThrowableTrident() >= 0));
        Decision decision = plan.decision();
        maneuver = engagement.stabilizeManeuver(plan.maneuver(), visible,
                getHealth() / Math.max(1.0F, getMaxHealth()), distance, now);
        maneuver = HunterEncounterPolicy.applyRole(maneuver, encounterRole, visible,
                health, squadSize, distance, isInWaterOrBubble(), now >= nextFlankTick);
        Weapon selected = decision.weapon();
        // Encounter role is a preference, not a replacement for personal survival.
        if (visible && encounterRole == HunterEncounterPolicy.Role.LEADER
                && maneuver != Maneuver.RETREAT && squadSize > 1 && distance < 12.0 && (hasWeaponType(SwordItem.class) || hasWeaponType(AxeItem.class))) {
            selected = targetHasShield && hasWeaponType(AxeItem.class) ? Weapon.AXE
                    : hasWeaponType(SwordItem.class) ? Weapon.SWORD : Weapon.AXE;
        } else if (visible && encounterRole == HunterEncounterPolicy.Role.RANGED
                && distance >= 5.0 && distance <= 16.0 && maneuver != Maneuver.RETREAT) {
            if (findArrowSlot() >= 0 && hasWeaponType(BowItem.class)) selected = Weapon.BOW;
            else if (hasUsableCrossbow()) selected = Weapon.CROSSBOW;
        }
        if (visible && hasWeaponType(MaceItem.class) && !targetHasShield
                && MaceItem.canSmashAttack(this) && target.getY() < getY()
                && distance <= 4.5) selected = Weapon.MACE;
        SwarmExperienceMemory.Estimate maceExperience =
                experienceMemory.estimate(EXPERIENCE_MACE_KEY, now);
        if (selected == Weapon.MACE && maceExperience != null
                && maceExperience.confidence() >= 0.60
                && maceExperience.successRate() < 0.35
                && performanceMode != SwarmPerformanceGovernorPolicy.Mode.CRITICAL) {
            if (hasWeaponType(SwordItem.class)) selected = Weapon.SWORD;
            else if (hasWeaponType(AxeItem.class)) selected = Weapon.AXE;
        }
        lastSelectedWeapon = selected;
        lastSelectedUtility = decision.utility();
        lastDecisionReason = maneuver == Maneuver.RETREAT ? "personal-survival-retreat"
                : targetHasShield ? "shield-counter-and-formation-role"
                : threat.retreating() ? "intercept-retreating-player"
                : threat.strafing() ? "lead-strafing-player"
                : encounterRole == HunterEncounterPolicy.Role.FLANKER ? "distributed-flank-assignment"
                : encounterRole == HunterEncounterPolicy.Role.RANGED ? "distributed-ranged-support"
                : "visible-target-tactical-policy";
        // Keep the current weapon through its attack cycle; escape an empty
        // ranged weapon immediately, but never interrupt a live draw.
        ItemStack held = getMainHandItem();
        boolean depleted = held.isEmpty() || (held.getItem() instanceof BowItem && findArrowSlot() < 0)
                || (held.getItem() instanceof CrossbowItem && !CrossbowItem.isCharged(held) && findArrowSlot() < 0);
        if (PlayerHunterTacticsPolicy.canChangeWeapon(now, nextWeaponSwitchTick, depleted,
                isUsingItem() && getUsedItemHand() == InteractionHand.MAIN_HAND)) {
            switchWeaponType(selected);
            if (!ItemStack.matches(held, getMainHandItem())) nextWeaponSwitchTick = now + 40;
        }
        // A lone hunter or point man presses rather than orbiting.
        if (maneuver == Maneuver.FLANK && (squadSize < 2 || groupLeader
                || distance <= 3.0 || now < nextFlankTick || prefersRangedSupport()
                || encounterRole == HunterEncounterPolicy.Role.RECOVER)) {
            maneuver = Maneuver.PRESS;
        }

        if (decision.raiseShield() && !prefersRangedSupport()
                && !getOffhandItem().is(Items.TOTEM_OF_UNDYING)) {
            equipOffhand(Items.SHIELD);
            if (getOffhandItem().is(Items.SHIELD) && !isUsingItem()) {
                startUsingItem(InteractionHand.OFF_HAND);
            }
        } else if (isUsingItem() && getUsedItemHand() == InteractionHand.OFF_HAND) {
            stopUsingItem();
        }

        Utility utility = decision.utility();
        if (!usedSurvival && visible && maneuver != Maneuver.RETREAT && now >= nextOffenseTick) {
            switch (utility) {
                case ENDER_PEARL -> useEnderPearl(target);
                case LAVA_BUCKET -> useLavaBucketTrap(target);
                case SPLASH_POTION -> throwSplashPotion(target);
                case THROW_TRIDENT -> tryThrowStoredTrident(target);
                default -> { return; }
            }
            nextOffenseTick = now + utilityCooldown(utility);
        }
    }

    private void observeLocalEnvironment(Player target, long now) {
        Vec3 direction = target.position().subtract(position()).normalize();
        BlockPos ahead = BlockPos.containing(
                getX() + direction.x * 1.25,
                getY(),
                getZ() + direction.z * 1.25);
        var state = classifyLocalCell(ahead);
        if (state != SwarmLocalEnvironmentMemory.Traversability.UNKNOWN) {
            environmentMemory.observe(ahead.asLong(), state, 1.0, now);
        } else {
            environmentMemory.invalidate(ahead.asLong());
        }
        lastEnvironmentState = state.name();
    }

    private SwarmLocalEnvironmentMemory.Traversability classifyLocalCell(BlockPos feet) {
        var unknown = SwarmLocalEnvironmentMemory.Traversability.UNKNOWN;
        if (!level().hasChunkAt(feet) || !level().hasChunkAt(feet.below())
                || !level().hasChunkAt(feet.above()) || level().isOutsideBuildHeight(feet)
                || level().isOutsideBuildHeight(feet.below()) || level().isOutsideBuildHeight(feet.above())) {
            return unknown;
        }
        BlockState floor = level().getBlockState(feet.below());
        BlockState body = level().getBlockState(feet);
        BlockState head = level().getBlockState(feet.above());
        if (hazardous(floor) || hazardous(body) || hazardous(head))
            return SwarmLocalEnvironmentMemory.Traversability.HAZARDOUS;
        if (!body.getFluidState().isEmpty() || !head.getFluidState().isEmpty())
            return unknown;
        if (!body.isAir() || !head.isAir())
            return SwarmLocalEnvironmentMemory.Traversability.BLOCKED;
        if (!floor.blocksMotion())
            return SwarmLocalEnvironmentMemory.Traversability.UNSUPPORTED;
        return SwarmLocalEnvironmentMemory.Traversability.CLEAR;
    }

    private static boolean hazardous(BlockState state) {
        return state.is(Blocks.LAVA) || state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.CACTUS) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.POWDER_SNOW);
    }

    public String hunterTelemetry(long now) {
        long observationAge = lastDirectObservationTick == Long.MIN_VALUE
                ? -1 : Math.max(0, now - lastDirectObservationTick);
        SwarmExperienceMemory.Estimate mace = experienceMemory.estimate(EXPERIENCE_MACE_KEY, now);
        String learning = mace == null ? "untrained" : String.format(java.util.Locale.ROOT,
                "maceSuccess=%.2f,maceConfidence=%.2f,maceSamples=%d",
                mace.successRate(), mace.confidence(), mace.observations());
        return "Hunter#" + getId()
                + " role=" + encounterRole
                + " squad=" + squadSize
                + " slot=" + squadSlot
                + " weapon=" + lastSelectedWeapon
                + " heldWeapon=" + getMainHandItem().getItem()
                + " utility=" + lastSelectedUtility
                + " maneuver=" + maneuver
                + " reason=" + lastDecisionReason
                + " directObservationAge=" + observationAge
                + " environment=" + lastEnvironmentState
                + " brainP95Ms=" + String.format(java.util.Locale.ROOT, "%.3f", brainP95Ms)
                + " hunterLocalPerformanceMode=" + performanceMode
                + " confirmedMaceHits=" + confirmedMaceHits
                + " failedMaceAttempts=" + failedMaceAttempts
                + " routeQueries=" + routeQueries + " rejected=" + routeRejected
                + " arrivals=" + routeArrivals + " interrupted=" + routeInterrupted
                + " leaseConflicts=" + leaseConflicts
                + " localCells=" + environmentMemory.size(now)
                + " failedRouteCells=" + failedRouteMemory.size(now)
                + " flankLearning=" + describeExperience(EXPERIENCE_FLANK_KEY, now)
                + " retreatLearning=" + describeExperience(EXPERIENCE_RETREAT_KEY, now)
                + " learning=" + learning;
    }

    private String describeExperience(long key, long now) {
        var estimate = experienceMemory.estimate(key, now);
        return estimate == null ? "untrained" : String.format(java.util.Locale.ROOT,
                "%.2f@%.2f/%d", estimate.successRate(), estimate.confidence(), estimate.observations());
    }

    private boolean isLowClearanceToward(Player target) {
        Vec3 direction = target.position().subtract(position()).normalize();
        BlockPos ahead = BlockPos.containing(
                getX() + direction.x * 0.9, getY(), getZ() + direction.z * 0.9);
        return level().hasChunkAt(ahead) && level().getBlockState(ahead).isAir()
                && level().getBlockState(ahead.above()).blocksMotion();
    }

    private boolean isNarrowPassageToward(Player target) {
        Vec3 direction = target.position().subtract(position()).normalize();
        Vec3 side = new Vec3(-direction.z, 0.0, direction.x);
        BlockPos ahead = BlockPos.containing(
                getX() + direction.x * 0.9, getY(), getZ() + direction.z * 0.9);
        BlockPos left = BlockPos.containing(ahead.getX() + side.x, ahead.getY(), ahead.getZ() + side.z);
        BlockPos right = BlockPos.containing(ahead.getX() - side.x, ahead.getY(), ahead.getZ() - side.z);
        return level().hasChunkAt(left) && level().hasChunkAt(right)
                && level().getBlockState(left).blocksMotion()
                && level().getBlockState(right).blocksMotion();
    }

    private void switchWeaponType(Weapon weapon) {
        Class<? extends Item> type = switch (weapon) {
            case SWORD -> SwordItem.class;
            case AXE -> AxeItem.class;
            case BOW -> BowItem.class;
            case CROSSBOW -> CrossbowItem.class;
            case TRIDENT -> TridentItem.class;
            case MACE -> MaceItem.class;
        };
        if (weapon == Weapon.BOW && findArrowSlot() < 0) return;
        if (weapon == Weapon.CROSSBOW && !hasUsableCrossbow()) return;

        ItemStack current = getMainHandItem();
        double currentScore = type.isInstance(current.getItem())
                && (weapon != Weapon.CROSSBOW || CrossbowItem.isCharged(current) || findArrowSlot() >= 0)
                ? weaponScore(current) : -1.0;
        int bestSlot = -1;
        double bestScore = currentScore;
        for (int i = 0; i < arsenal.getContainerSize(); i++) {
            ItemStack candidate = arsenal.getItem(i);
            if (!type.isInstance(candidate.getItem())) continue;
            if (weapon == Weapon.CROSSBOW && !CrossbowItem.isCharged(candidate)
                    && findArrowSlot() < 0) continue;
            double score = weaponScore(candidate);
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        if (bestSlot < 0) return;
        swapEquipment(bestSlot, EquipmentSlot.MAINHAND);
    }

    private double weaponScore(ItemStack stack) {
        return baseWeaponScore(stack) * durabilityFactor(stack)
                + (stack.isEnchanted() ? 0.8 : 0.0)
                + (stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack) ? 2.0 : 0.0);
    }

    private double baseWeaponScore(ItemStack stack) {
        Item item = stack.getItem();
        if (item == Items.NETHERITE_SWORD || item == Items.NETHERITE_AXE) return 10.0;
        if (item == Items.DIAMOND_SWORD || item == Items.DIAMOND_AXE) return 9.0;
        if (item == Items.IRON_SWORD || item == Items.IRON_AXE) return 7.0;
        if (item == Items.STONE_SWORD || item == Items.STONE_AXE) return 5.0;
        if (item == Items.GOLDEN_SWORD || item == Items.GOLDEN_AXE) return 4.0;
        if (item == Items.WOODEN_SWORD || item == Items.WOODEN_AXE) return 3.0;
        if (item instanceof BowItem || item instanceof CrossbowItem) return 5.0;
        if (item instanceof TridentItem || item instanceof MaceItem) return 8.0;
        return 1.0;
    }

    private boolean hasWeaponType(Class<? extends Item> type) {
        if (type.isInstance(getMainHandItem().getItem())) return true;
        for (int i = 0; i < arsenal.getContainerSize(); i++) {
            if (type.isInstance(arsenal.getItem(i).getItem())) return true;
        }
        return false;
    }

    private int utilityCooldown(Utility utility) {
        return switch (utility) {
            case WATER_BUCKET -> 12;
            case HEALING_POTION -> 40;
            case GOLDEN_APPLE -> 80;
            case ENDER_PEARL -> 50;
            case LAVA_BUCKET -> 60;
            case SPLASH_POTION -> 30;
            case THROW_TRIDENT -> 70;
            case NONE -> 0;
        };
    }

    private void equipOffhand(Item item) {
        if (getOffhandItem().is(item)) return;
        int slot = findItem(item);
        if (slot >= 0) swapEquipment(slot, EquipmentSlot.OFFHAND);
    }

    /** Exchange the selected slot directly, including when all 12 slots are full. */
    private void swapEquipment(int source, EquipmentSlot destination) {
        ItemStack candidate = arsenal.getItem(source);
        if (candidate.isEmpty()) return;
        ItemStack previous = getItemBySlot(destination).copy();
        // Equipment candidates are non-stackable. Keep a defensive rollback for modded stacks.
        if (candidate.getCount() != 1) return;
        if (isUsingItem() && ((destination == EquipmentSlot.MAINHAND
                && getUsedItemHand() == InteractionHand.MAIN_HAND)
                || (destination == EquipmentSlot.OFFHAND
                && getUsedItemHand() == InteractionHand.OFF_HAND))) stopUsingItem();
        arsenal.setItem(source, previous);
        setItemSlot(destination, candidate);
    }

    private boolean isHealingPotion(ItemStack stack) {
        if (!stack.is(Items.POTION)) return false;
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        return contents != null && (contents.potion().filter(Potions.HEALING::equals).isPresent()
                || contents.potion().filter(Potions.STRONG_HEALING::equals).isPresent());
    }

    private int findHealingPotion() {
        for (int i = 0; i < arsenal.getContainerSize(); i++) {
            if (isHealingPotion(arsenal.getItem(i))) return i;
        }
        return -1;
    }

    private boolean hasHealingPotion() {
        return findHealingPotion() >= 0;
    }

    private void useHealingPotion() {
        int slot = findHealingPotion();
        if (slot < 0) return;
        ItemStack potion = arsenal.removeItem(slot, 1);
        if (potion.isEmpty()) return;
        heal(Math.min(10.0F, getMaxHealth() - getHealth()));
        addEffect(new MobEffectInstance(MobEffects.REGENERATION, 160, 1));
        addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 0));
        playSound(SoundEvents.GENERIC_DRINK, 0.9F, 0.9F + getRandom().nextFloat() * 0.2F);
        storeItem(new ItemStack(Items.GLASS_BOTTLE));
    }

    private void useGoldenApple() {
        ItemStack apple = takeItem(Items.GOLDEN_APPLE);
        if (apple.isEmpty()) return;
        addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1));
        addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 2400, 0));
        playSound(SoundEvents.GENERIC_EAT, 0.9F, 1.0F);
    }

    private boolean isSlownessPotion(ItemStack stack) {
        if (!stack.is(Items.SPLASH_POTION)) return false;
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        return contents != null && contents.potion().filter(Potions.SLOWNESS::equals).isPresent();
    }

    private int findSlownessPotion() {
        for (int i = 0; i < arsenal.getContainerSize(); i++) {
            if (isSlownessPotion(arsenal.getItem(i))) return i;
        }
        return -1;
    }

    private void throwSplashPotion(Player target) {
        int slot = findSlownessPotion();
        if (slot < 0 || !hasLineOfSight(target) || allyInFiringLane(target)) return;
        ItemStack potion = arsenal.removeItem(slot, 1);
        if (potion.isEmpty()) return;
        ThrownPotion projectile = new ThrownPotion(level(), this);
        projectile.setItem(potion);
        Vec3 aim = target.position().subtract(position());
        double horizontal = aim.horizontalDistance();
        projectile.shoot(aim.x, aim.y + horizontal * 0.18, aim.z, 0.78F, 4.0F);
        if (level().addFreshEntity(projectile)) {
            playSound(SoundEvents.SPLASH_POTION_THROW, 0.8F, 0.95F);
        } else {
            storeItem(potion);
        }
    }

    private void useEnderPearl(Player target) {
        if (!hasLineOfSight(target) || distanceToSqr(target) > 256.0) return;
        ItemStack pearl = takeItem(Items.ENDER_PEARL);
        if (pearl.isEmpty()) return;
        Vec3 away = position().subtract(target.position());
        Vec3 forward = away.horizontalDistanceSqr() < 1.0E-6
                ? new Vec3(1.0, 0.0, 0.0) : new Vec3(away.x, 0.0, away.z).normalize();
        Vec3 side = new Vec3(-forward.z, 0.0, forward.x);
        Vec3[] candidates = {
                target.position().add(side.scale(3.5)).add(forward.scale(2.0)),
                target.position().subtract(side.scale(3.5)).add(forward.scale(2.0)),
                target.position().add(forward.scale(4.5))
        };
        for (Vec3 candidate : candidates) {
            BlockPos feet = BlockPos.containing(candidate.x, candidate.y, candidate.z);
            if (!level().hasChunkAt(feet) || !level().getBlockState(feet.below()).blocksMotion()
                    || !level().getBlockState(feet).isAir()
                    || !level().getBlockState(feet.above()).isAir()) {
                continue;
            }
            if (randomTeleport(candidate.x, candidate.y, candidate.z, true)) {
                playSound(SoundEvents.ENDERMAN_TELEPORT, 0.9F, 1.1F);
                hurt(damageSources().fall(), 5.0F);
                return;
            }
        }
        storeItem(pearl);
    }

    private void useWaterBucketForFall() {
        if (!mayPlaceFluids() || temporaryWaterPos != null || level().dimensionType().ultraWarm()
                || getDeltaMovement().y > -0.35
                || findItem(Items.WATER_BUCKET) < 0) {
            return;
        }

        BlockPos origin = blockPosition();
        for (int depth = 0; depth <= 4; depth++) {
            BlockPos place = origin.below(depth);
            if (!level().hasChunkAt(place) || !level().hasChunkAt(place.below())) return;
            if (!isSafeLavaTrapCell(place)) {
                continue;
            }

            ItemStack waterBucket = takeItem(Items.WATER_BUCKET);
            if (waterBucket.isEmpty()) return;
            if (level().setBlock(place, Blocks.WATER.defaultBlockState(), 3)) {
                temporaryWaterPos = place.immutable();
                temporaryWaterExpiresAt = level().getGameTime() + 30;
                storeItem(new ItemStack(Items.BUCKET));
                // Vanilla water contact, not remote placement, cancels fall damage.
                playSound(SoundEvents.BUCKET_EMPTY, 0.8F, 1.0F);
            } else {
                storeItem(waterBucket);
            }
            return;
        }
    }

    private void useWaterBucketDefensively() {
        if (!mayPlaceFluids() || temporaryWaterPos != null || !isOnFire() || level().dimensionType().ultraWarm()) return;
        BlockPos place = blockPosition();
        if (!isSafeLavaTrapCell(place)) return;

        ItemStack waterBucket = takeItem(Items.WATER_BUCKET);
        if (waterBucket.isEmpty()) return;
        if (level().setBlock(place, Blocks.WATER.defaultBlockState(), 3)) {
            temporaryWaterPos = place.immutable();
            temporaryWaterExpiresAt = level().getGameTime() + 30;
            clearFire();
            addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 120, 0));
            storeItem(new ItemStack(Items.BUCKET));
            playSound(SoundEvents.BUCKET_EMPTY, 0.8F, 1.0F);
        } else {
            storeItem(waterBucket);
        }
    }

    private void useLavaBucketTrap(Player target) {
        if (!mayPlaceFluids() || temporaryLavaPos != null) return;
        BlockPos trap = target.blockPosition();
        if (!isSafeLavaTrapCell(trap) || !level().getBlockState(trap).isAir()) return;
        ItemStack lavaBucket = takeItem(Items.LAVA_BUCKET);
        if (lavaBucket.isEmpty()) return;
        if (level().setBlock(trap, Blocks.LAVA.defaultBlockState(), 3)) {
            temporaryLavaPos = trap.immutable();
            temporaryLavaExpiresAt = level().getGameTime() + 80;
            storeItem(new ItemStack(Items.BUCKET));
            playSound(SoundEvents.BUCKET_EMPTY_LAVA, 0.9F, 1.0F);
        } else {
            storeItem(lavaBucket);
        }
    }

    /**
     * Restricts bucket placement to a one-block contained cell with a solid
     * floor and four solid sides. This avoids free-flowing lava/water grief.
     */
    private boolean mayPlaceFluids() {
        return level().getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING);
    }

    private boolean isSafeLavaTrapCell(BlockPos pos) {
        if (!level().hasChunkAt(pos) || !level().hasChunkAt(pos.below())
                || !level().getBlockState(pos).isAir()
                || !level().getBlockState(pos.below()).blocksMotion()) {
            return false;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (!level().hasChunkAt(pos.relative(direction))
                    || !level().getBlockState(pos.relative(direction)).blocksMotion()) return false;
        }
        return true;
    }

    @Override
    public void die(DamageSource source) {
        if (!level().isClientSide) expireTemporaryFluids(Long.MAX_VALUE);
        super.die(source);
    }

    private void expireTemporaryFluids(long now) {
        if (temporaryWaterPos != null && now >= temporaryWaterExpiresAt
                && level().hasChunkAt(temporaryWaterPos)) {
            BlockState state = level().getBlockState(temporaryWaterPos);
            if (state.is(Blocks.WATER) && state.getFluidState().isSource()) {
                level().setBlock(temporaryWaterPos, Blocks.AIR.defaultBlockState(), 3);
                replaceBucket(Items.BUCKET, Items.WATER_BUCKET);
            }
            temporaryWaterPos = null;
            temporaryWaterExpiresAt = Long.MIN_VALUE;
        }
        if (temporaryLavaPos != null && now >= temporaryLavaExpiresAt
                && level().hasChunkAt(temporaryLavaPos)) {
            BlockState state = level().getBlockState(temporaryLavaPos);
            if (state.is(Blocks.LAVA) && state.getFluidState().isSource()) {
                level().setBlock(temporaryLavaPos, Blocks.AIR.defaultBlockState(), 3);
                replaceBucket(Items.BUCKET, Items.LAVA_BUCKET);
            }
            temporaryLavaPos = null;
            temporaryLavaExpiresAt = Long.MIN_VALUE;
        }
    }

    private void replaceBucket(Item emptyBucket, Item filledBucket) {
        ItemStack empty = takeItem(emptyBucket);
        if (empty.isEmpty()) return;
        if (!storeItem(new ItemStack(filledBucket))) {
            storeItem(empty);
        }
    }

    public boolean prefersDirectEngagement(Player target) {
        return hasLineOfSight(target) && (distanceToSqr(target) <= (prefersRangedSupport() ? 256 : 36)
                || squadSize < 2 || groupLeader);
    }

    private void resetEncounter(java.util.UUID target) {
        encounterTarget = target;
        squadSize = 1;
        squadSlot = 0;
        if (target != null) groupLeader = true;
        encounterRole = groupLeader ? HunterEncounterPolicy.Role.LEADER : HunterEncounterPolicy.Role.COMPANION;
    }

    private void updateLeadership() {
        if (!(getTarget() instanceof Player opponent) || !opponent.isAlive()
                || opponent.isCreative() || opponent.isSpectator()) {
            resetEncounter(null);
            if (!groupLeader) {
                boolean nearbyLeader = !level().getEntitiesOfClass(PlayerHunter.class,
                        getBoundingBox().inflate(COMMAND_RADIUS),
                        other -> other != this && other.groupLeader && other.isAlive()).isEmpty();
                if (!nearbyLeader) {
                    groupLeader = true;
                    encounterRole = HunterEncounterPolicy.Role.LEADER;
                }
            }
            return;
        }
        if (!hasLineOfSight(opponent)) {
            if (!opponent.getUUID().equals(encounterTarget)) lastDirectObservationTick = Long.MIN_VALUE;
            resetEncounter(opponent.getUUID());
            return;
        }
        if (!opponent.getUUID().equals(encounterTarget)) {
            resetEncounter(opponent.getUUID());
            lastDirectObservationTick = Long.MIN_VALUE;
        }
        // Use a bounded capability sample from the local encounter. The engine's
        // spatial lookup may return more entities; inventory inspections are capped.
        var candidates = level().getEntitiesOfClass(PlayerHunter.class,
                getBoundingBox().inflate(COMMAND_RADIUS), other -> other.isAlive() && !other.isNoAi()
                        && other.getTarget() == opponent);
        var squad = HunterEncounterPolicy.sampleLocalPeers(candidates, this, PlayerHunter::getUUID);
        squadSize = squad.size();
        squadSlot = Math.max(0, squad.indexOf(this));
        var assignments = HunterEncounterPolicy.assign(squad.stream()
                .map(h -> new HunterEncounterPolicy.Member(h.getUUID(),
                        h.hasUsableCrossbow() || (h.hasWeaponType(BowItem.class) && h.findArrowSlot() >= 0),
                        h.hasWeaponType(SwordItem.class) || h.hasWeaponType(AxeItem.class),
                        h.getHealth() / Math.max(1.0F, h.getMaxHealth())))
                .toList());
        encounterRole = assignments.stream().filter(a -> a.id().equals(getUUID()))
                .findFirst().orElseThrow().role();
        groupLeader = encounterRole == HunterEncounterPolicy.Role.LEADER;
        if (groupLeader) HunterCommandSystem.publishEncounter(this, opponent, COMMAND_RADIUS,
                level().getGameTime() / COMMAND_INTERVAL_TICKS);
    }

    private void pickUpUsefulItems() {
        if (!level().getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING)) return;
        AABB area = getBoundingBox().inflate(1.5, 1.0, 1.5);
        int picked = 0;
        for (ItemEntity itemEntity : level().getEntitiesOfClass(ItemEntity.class, area,
                item -> item.isAlive() && !item.hasPickUpDelay() && isUsefulItem(item.getItem()))) {
            ItemStack ground = itemEntity.getItem();
            if (ground.isEmpty()) continue;
            ItemStack one = ground.copy();
            one.setCount(1);
            if (!storeItem(one)) continue;
            ground.shrink(1);
            itemEntity.setItem(ground);
            if (ground.isEmpty()) itemEntity.discard();
            if (++picked >= 8) break;
        }
    }

    private boolean isUsefulItem(ItemStack stack) {
        Item item = stack.getItem();
        return item instanceof ArmorItem || item instanceof SwordItem
                || item instanceof AxeItem || item instanceof BowItem
                || item instanceof CrossbowItem
                || stack.is(Items.SHIELD) || isArrow(stack)
                || isHealingPotion(stack) || isSlownessPotion(stack)
                || stack.is(Items.ENDER_PEARL) || stack.is(Items.WATER_BUCKET)
                || stack.is(Items.LAVA_BUCKET) || stack.is(Items.GOLDEN_APPLE)
                || stack.is(Items.TRIDENT) || stack.is(Items.MACE)
                || stack.is(Items.TOTEM_OF_UNDYING);
    }

    private void equipStoredArmor() {
        EquipmentSlot[] slots = {
                EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.LEGS, EquipmentSlot.FEET
        };
        for (EquipmentSlot slot : slots) {
            ItemStack current = getItemBySlot(slot);
            double currentScore = armorScore(current);
            int bestIndex = -1;
            double bestScore = currentScore;
            for (int i = 0; i < arsenal.getContainerSize(); i++) {
                ItemStack candidate = arsenal.getItem(i);
                if (armorSlot(candidate) != slot) continue;
                double score = armorScore(candidate);
                if (score > bestScore) {
                    bestScore = score;
                    bestIndex = i;
                }
            }
            if (bestIndex < 0) continue;
            swapEquipment(bestIndex, slot);
        }
    }

    private double armorScore(ItemStack stack) {
        if (stack.isEmpty() || armorSlot(stack) == null) return 0.0;
        Item item = stack.getItem();
        double tier;
        if (item == Items.NETHERITE_HELMET || item == Items.NETHERITE_CHESTPLATE
                || item == Items.NETHERITE_LEGGINGS || item == Items.NETHERITE_BOOTS) {
            tier = 5.0;
        } else if (item == Items.DIAMOND_HELMET || item == Items.DIAMOND_CHESTPLATE
                || item == Items.DIAMOND_LEGGINGS || item == Items.DIAMOND_BOOTS) {
            tier = 4.0;
        } else if (item == Items.IRON_HELMET || item == Items.IRON_CHESTPLATE
                || item == Items.IRON_LEGGINGS || item == Items.IRON_BOOTS) {
            tier = 3.0;
        } else if (item == Items.CHAINMAIL_HELMET || item == Items.CHAINMAIL_CHESTPLATE
                || item == Items.CHAINMAIL_LEGGINGS || item == Items.CHAINMAIL_BOOTS) {
            tier = 2.2;
        } else if (item == Items.GOLDEN_HELMET || item == Items.GOLDEN_CHESTPLATE
                || item == Items.GOLDEN_LEGGINGS || item == Items.GOLDEN_BOOTS) {
            tier = 2.0;
        } else {
            tier = 1.0;
        }
        return tier * durabilityFactor(stack) + (stack.isEnchanted() ? 0.35 : 0.0);
    }

    private double durabilityFactor(ItemStack stack) {
        int maximum = stack.getMaxDamage();
        return maximum <= 0 ? 1.0
                : 0.55 + 0.45 * (1.0 - stack.getDamageValue() / (double) maximum);
    }

    private EquipmentSlot armorSlot(ItemStack stack) {
        Item item = stack.getItem();
        if (item == Items.LEATHER_HELMET || item == Items.CHAINMAIL_HELMET
                || item == Items.IRON_HELMET || item == Items.GOLDEN_HELMET
                || item == Items.DIAMOND_HELMET || item == Items.NETHERITE_HELMET) {
            return EquipmentSlot.HEAD;
        }
        if (item == Items.LEATHER_CHESTPLATE || item == Items.CHAINMAIL_CHESTPLATE
                || item == Items.IRON_CHESTPLATE || item == Items.GOLDEN_CHESTPLATE
                || item == Items.DIAMOND_CHESTPLATE || item == Items.NETHERITE_CHESTPLATE) {
            return EquipmentSlot.CHEST;
        }
        if (item == Items.LEATHER_LEGGINGS || item == Items.CHAINMAIL_LEGGINGS
                || item == Items.IRON_LEGGINGS || item == Items.GOLDEN_LEGGINGS
                || item == Items.DIAMOND_LEGGINGS || item == Items.NETHERITE_LEGGINGS) {
            return EquipmentSlot.LEGS;
        }
        if (item == Items.LEATHER_BOOTS || item == Items.CHAINMAIL_BOOTS
                || item == Items.IRON_BOOTS || item == Items.GOLDEN_BOOTS
                || item == Items.DIAMOND_BOOTS || item == Items.NETHERITE_BOOTS) {
            return EquipmentSlot.FEET;
        }
        return null;
    }

    private boolean hasWeapon(Item item) {
        if (getMainHandItem().is(item) || getOffhandItem().is(item)) return true;
        return findItem(item) >= 0;
    }

    private int findItem(Item item) {
        for (int i = 0; i < arsenal.getContainerSize(); i++) {
            if (arsenal.getItem(i).is(item)) return i;
        }
        return -1;
    }

    private ItemStack takeItem(Item item) {
        int slot = findItem(item);
        return slot < 0 ? ItemStack.EMPTY : arsenal.removeItem(slot, 1);
    }

    private boolean storeItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return true;
        // All-or-nothing insertion: callers may retain the original on failure.
        int capacity = 0;
        for (int i = 0; i < arsenal.getContainerSize(); i++) {
            ItemStack existing = arsenal.getItem(i);
            if (existing.isEmpty()) capacity += stack.getMaxStackSize();
            else if (ItemStack.isSameItemSameComponents(existing, stack)) {
                capacity += Math.max(0, existing.getMaxStackSize() - existing.getCount());
            }
        }
        if (capacity < stack.getCount()) return false;
        return arsenal.addItem(stack.copy()).isEmpty();
    }

    private boolean allyInFiringLane(net.minecraft.world.entity.LivingEntity target) {
        Vec3 from = getEyePosition();
        Vec3 to = target.getBoundingBox().getCenter();
        Vec3 delta = to.subtract(from);
        double lengthSquared = delta.lengthSqr();
        if (lengthSquared < 0.01) return true;
        AABB area = new AABB(from, to).inflate(0.75);
        for (PathfinderMob ally : level().getEntitiesOfClass(PathfinderMob.class, area,
                candidate -> candidate != this && candidate != target && candidate.isAlive()
                        && SwarmAgentProfiles.isSupported(candidate))) {
            Vec3 offset = ally.getBoundingBox().getCenter().subtract(from);
            double progress = offset.dot(delta) / lengthSquared;
            if (progress > 0 && progress < 1
                    && ally.getBoundingBox().inflate(0.35).contains(from.add(delta.scale(progress)))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isArrow(ItemStack stack) {
        return stack.is(Items.ARROW) || stack.is(Items.SPECTRAL_ARROW) || stack.is(Items.TIPPED_ARROW);
    }

    private int findArrowSlot() {
        for (int i = 0; i < arsenal.getContainerSize(); i++)
            if (isArrow(arsenal.getItem(i))) return i;
        return -1;
    }

    private boolean hasUsableCrossbow() {
        if (getMainHandItem().getItem() instanceof CrossbowItem
                && (CrossbowItem.isCharged(getMainHandItem()) || findArrowSlot() >= 0)) return true;
        for (int i = 0; i < arsenal.getContainerSize(); i++) {
            ItemStack stack = arsenal.getItem(i);
            if (stack.getItem() instanceof CrossbowItem
                    && (CrossbowItem.isCharged(stack) || findArrowSlot() >= 0)) return true;
        }
        return false;
    }

    @Override
    public ItemStack getProjectile(ItemStack weapon) {
        if (weapon.getItem() instanceof CrossbowItem) return loadingAmmo;
        if (weapon.getItem() instanceof BowItem) {
            int slot = findArrowSlot();
            return slot < 0 ? ItemStack.EMPTY : arsenal.getItem(slot);
        }
        return super.getProjectile(weapon);
    }

    /** Commit one real reserve arrow only if vanilla successfully charges the held crossbow. */
    public boolean tryLoadHeldCrossbow() {
        ItemStack weapon = getMainHandItem();
        if (level().isClientSide || !(weapon.getItem() instanceof CrossbowItem crossbow)
                || CrossbowItem.isCharged(weapon)) return false;
        int source = findArrowSlot();
        if (source < 0) return false;
        loadingAmmo = arsenal.getItem(source).copyWithCount(1);
        try {
            int charge = CrossbowItem.getChargeDuration(weapon, this);
            crossbow.releaseUsing(weapon, level(), this, Math.max(0, crossbow.getUseDuration(weapon, this) - charge));
            if (!CrossbowItem.isCharged(weapon)) return false;
            arsenal.removeItem(source, 1);
            return true;
        } finally {
            loadingAmmo = ItemStack.EMPTY;
        }
    }

    private boolean mayShoot(LivingEntity target) {
        return !level().isClientSide && target != null && target.isAlive()
                && hasLineOfSight(target) && distanceToSqr(target) <= 576.0
                && !allyInFiringLane(target);
    }

    /** Crossbow multishot and enchantments run through the actual vanilla firing implementation. */
    @Override
    public void performRangedAttack(LivingEntity target, float velocity) {
        if (!mayShoot(target)) return;
        ItemStack weapon = getMainHandItem();
        if (weapon.getItem() instanceof CrossbowItem crossbow) {
            if (!CrossbowItem.isCharged(weapon)) return;
            ChargedProjectiles loaded = weapon.get(DataComponents.CHARGED_PROJECTILES);
            if (loaded == null || loaded.isEmpty()) return;
            // A broader corridor protects nearby allies from multishot and rockets.
            if ((loaded.getItems().size() > 1 || loaded.contains(Items.FIREWORK_ROCKET))
                    && allyInWideFiringLane(target)) return;
            crossbow.performShooting(level(), this, InteractionHand.MAIN_HAND, weapon,
                    loaded.contains(Items.FIREWORK_ROCKET) ? 1.6F : 3.15F,
                    Math.max(2, 14 - level().getDifficulty().getId() * 4), target);
            return;
        }
        if (!(weapon.getItem() instanceof BowItem)) return;
        int source = findArrowSlot();
        if (source < 0) {
            switchWeaponType(Weapon.SWORD);
            return;
        }
        ItemStack arrowStack = arsenal.removeItem(source, 1);
        AbstractArrow arrow = ProjectileUtil.getMobArrow(this, arrowStack, Math.min(1.0F, velocity), weapon);
        Vec3 lead = predictedAim(target);
        double dx = lead.x - getX();
        double dy = target.getY(0.3333333333333333) - arrow.getY();
        double dz = lead.z - getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        arrow.shoot(dx, dy + horizontal * 0.2, dz, velocity,
                Math.max(2, 14 - level().getDifficulty().getId() * 4));
        if (level().addFreshEntity(arrow)) {
            weapon.hurtAndBreak(1, this, EquipmentSlot.MAINHAND);
            playSound(SoundEvents.SKELETON_SHOOT, 1.0F, 0.95F + getRandom().nextFloat() * 0.1F);
        } else {
            storeItem(arrowStack);
        }
    }

    private Vec3 predictedAim(LivingEntity target) {
        if (target instanceof Player player) {
            TargetObservation observation = new TargetObservation(
                    player.getUUID(), level().getGameTime(), player.getX(), player.getY(), player.getZ(),
                    player.getLookAngle().x, player.getLookAngle().z,
                    player.getDeltaMovement().x, player.getDeltaMovement().z);
            TargetPredictionPolicy.Prediction prediction = TargetPredictionPolicy.predict(
                    observation, level().getGameTime(), 0.85, 5, 7, 4.5);
            if (Double.isFinite(prediction.x()) && Double.isFinite(prediction.z()))
                return new Vec3(prediction.x(), target.getY(), prediction.z());
        }
        return target.position();
    }

    private boolean allyInWideFiringLane(LivingEntity target) {
        Vec3 from = getEyePosition(), to = target.getBoundingBox().getCenter();
        return !level().getEntitiesOfClass(PathfinderMob.class, new AABB(from, to).inflate(4.0),
                candidate -> candidate != this && candidate != target && candidate.isAlive()
                        && SwarmAgentProfiles.isSupported(candidate)).isEmpty();
    }

    private int findThrowableTrident() {
        // Keep another melee weapon; do not throw enchanted spears whose Loyalty
        // return behaviour is player-oriented, or a nearly broken spear.
        if (!hasWeaponType(SwordItem.class) && !hasWeaponType(AxeItem.class)
                && !hasWeaponType(MaceItem.class)) return -1;
        for (int i = 0; i < arsenal.getContainerSize(); i++) {
            ItemStack stack = arsenal.getItem(i);
            if (stack.is(Items.TRIDENT) && !stack.isEnchanted()
                    && stack.getMaxDamage() - stack.getDamageValue() > 1) return i;
        }
        return -1;
    }

    /** Transfers the actual spare spear into one recoverable vanilla projectile. */
    public boolean tryThrowStoredTrident(LivingEntity target) {
        if (!mayShoot(target) || distanceToSqr(target) < 36.0 || distanceToSqr(target) > 256.0)
            return false;
        int source = findThrowableTrident();
        if (source < 0) return false;
        ItemStack spear = arsenal.getItem(source).copyWithCount(1);
        spear.setDamageValue(spear.getDamageValue() + 1);
        ThrownTrident projectile = new ThrownTrident(level(), this, spear);
        projectile.pickup = AbstractArrow.Pickup.ALLOWED;
        Vec3 aim = predictedAim(target).subtract(position());
        projectile.shoot(aim.x, target.getY(0.33) - projectile.getY()
                + aim.horizontalDistance() * 0.12, aim.z, 1.9F, 4.0F);
        if (!level().addFreshEntity(projectile)) return false;
        arsenal.removeItem(source, 1);
        playSound(SoundEvents.TRIDENT_THROW.value(), 1.0F, 1.0F);
        return true;
    }

    /**
     * Uses the vanilla MaceItem damage-bonus calculation for a real descending
     * hit. Mob.doHurtTarget does not run the player weapon-bonus hook, so
     * the bonus must be applied in the same single damage event here.
     */
    public boolean tryDescendingMaceStrike(LivingEntity target) {
        long now = level().getGameTime();
        ItemStack mace = getMainHandItem();
        if (level().isClientSide || now < nextMaceStrikeTick
                || !(mace.getItem() instanceof MaceItem)
                || target == null || !target.isAlive()
                || (target instanceof Player player && (player.isCreative() || player.isSpectator()))
                || target.isBlocking() || !hasLineOfSight(target)
                || getDeltaMovement().y >= -0.15 || !MaceItem.canSmashAttack(this)
                || target.getY() >= getY() || distanceToSqr(target) > 6.25) return false;

        DamageSource source = damageSources().mobAttack(this);
        float baseDamage = (float) getAttributeValue(Attributes.ATTACK_DAMAGE);
        float smashBonus = mace.getItem().getAttackDamageBonus(target, baseDamage, source);
        if (!Float.isFinite(smashBonus) || smashBonus <= 0.0F) return false;

        nextMaceStrikeTick = now + 24;
        swing(InteractionHand.MAIN_HAND);
        boolean hit = target.hurt(source, baseDamage + smashBonus);
        if (performanceMode != SwarmPerformanceGovernorPolicy.Mode.CRITICAL)
            experienceMemory.recordVerifiedOutcome(EXPERIENCE_MACE_KEY, hit, now);
        if (hit) {
            confirmedMaceHits++;
            mace.hurtAndBreak(1, this, EquipmentSlot.MAINHAND);
            Vec3 away = target.position().subtract(position()).normalize();
            target.push(away.x * 0.35, 0.18, away.z * 0.35);
            resetFallDistance();
        } else {
            failedMaceAttempts++;
        }
        return hit;
    }

    /** Native charged component survives interruptions and equipment swapping. */
    private final class HunterCrossbowGoal extends Goal {
        HunterCrossbowGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() {
            return getTarget() != null && getTarget().isAlive()
                    && getMainHandItem().getItem() instanceof CrossbowItem
                    && (CrossbowItem.isCharged(getMainHandItem()) || findArrowSlot() >= 0);
        }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void stop() {
            if (isUsingItem() && getUsedItemHand() == InteractionHand.MAIN_HAND) stopUsingItem();
            getNavigation().stop();
        }
        @Override public void tick() {
            var target = getTarget();
            if (target == null) return;
            getLookControl().setLookAt(target, 30.0F, 30.0F);
            ItemStack weapon = getMainHandItem();
            if (distanceToSqr(target) > 400.0 || !hasLineOfSight(target)) {
                if (isUsingItem() && getUsedItemHand() == InteractionHand.MAIN_HAND) stopUsingItem();
                if (tickCount % 10 == 0) getNavigation().moveTo(target, 1.05);
                return;
            }
            getNavigation().stop();
            long now = level().getGameTime();
            if (now < nextCrossbowShotTick) return;
            if (CrossbowItem.isCharged(weapon)) {
                performRangedAttack(target, 3.15F);
                nextCrossbowShotTick = now + (CrossbowItem.isCharged(weapon) ? 6 : 20);
                return;
            }
            if (!isUsingItem()) startUsingItem(InteractionHand.MAIN_HAND);
            if (isUsingItem() && getUsedItemHand() == InteractionHand.MAIN_HAND
                    && getTicksUsingItem() >= CrossbowItem.getChargeDuration(weapon, PlayerHunter.this)) {
                stopUsingItem();
                if (tryLoadHeldCrossbow()) nextCrossbowShotTick = now + 6;
                else nextCrossbowShotTick = now + 12;
            }
        }
    }

    private SwarmTaskLeaseBoard maneuverLeases() {
        return MANEUVER_LEASES.computeIfAbsent(level(), ignored -> new SwarmTaskLeaseBoard(128));
    }

    /** Short, path-checked repositioning with bounded leases and verified outcomes. */
    private final class HunterManeuverGoal extends Goal {
        private Path path;
        private BlockPos destination;
        private long until;
        private Player opponent;
        private Maneuver planned;
        private boolean leaseHeld;

        HunterManeuverGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() {
            long now = level().getGameTime();
            if (maneuver == Maneuver.PRESS || now < nextManeuverTick
                    || (maneuver == Maneuver.FLANK && performanceMode == SwarmPerformanceGovernorPolicy.Mode.CRITICAL)
                    || !(getTarget() instanceof Player player) || !hasLineOfSight(player)
                    || !onGround()) return false;
            nextManeuverTick = now + 30;
            Vec3 away = position().subtract(player.position());
            away = new Vec3(away.x, 0, away.z).normalize();
            if (away.horizontalDistanceSqr() < 0.01) return false;
            Vec3 side = new Vec3(-away.z, 0, away.x);
            double sign = (squadSlot & 1) == 0 ? 1 : -1;
            boolean retreat = maneuver == Maneuver.RETREAT;
            Vec3 first = retreat ? away.scale(4)
                    : side.scale(2.5 * sign).subtract(away.scale(1.5));
            Vec3 second = retreat ? away.scale(3).add(side.scale(sign))
                    : side.scale(-2.5 * sign).subtract(away.scale(1.5));
            // In constrained mode defer only optional flank queries, never retreat.
            int attempts = !retreat && performanceMode != SwarmPerformanceGovernorPolicy.Mode.NORMAL ? 1 : 2;
            Vec3[] offsets = {first, second};
            int attemptedQueries = 0;
            for (int i = 0; i < attempts; i++) {
                BlockPos feet = BlockPos.containing(position().add(offsets[i]));
                long key = feet.asLong();
                var state = classifyLocalCell(feet);
                if (state == SwarmLocalEnvironmentMemory.Traversability.UNKNOWN) environmentMemory.invalidate(key);
                else environmentMemory.observe(key, state, 1.0, now);
                if (state != SwarmLocalEnvironmentMemory.Traversability.CLEAR) continue;
                // Recently failed paths suppress optional retries, but never override fresh safety.
                if (!retreat && failedRouteMemory.get(key, now) != null) continue;
                // Do not let a full lease table block emergency retreat.
                boolean claimed = !retreat && maneuverLeases().tryClaim(key, getUUID(), now, 25);
                if (!retreat && !claimed) { leaseConflicts++; continue; }
                routeQueries++;
                attemptedQueries++;
                Path candidate = getNavigation().createPath(feet, 0);
                if (candidate != null && candidate.canReach()) {
                    path = candidate;
                    destination = feet;
                    leaseHeld = claimed;
                    opponent = player;
                    planned = maneuver;
                    return true;
                }
                if (claimed) maneuverLeases().release(key, getUUID());
                routeRejected++;
                if (!retreat && performanceMode != SwarmPerformanceGovernorPolicy.Mode.CRITICAL)
                    failedRouteMemory.observe(key, SwarmLocalEnvironmentMemory.Traversability.BLOCKED, 1.0, now);
                recordRouteOutcome(retreat ? EXPERIENCE_RETREAT_KEY : EXPERIENCE_FLANK_KEY, false, now);
            }
            if (!retreat && attemptedQueries > 0) {
                nextFlankTick = now + HunterEncounterPolicy.flankCooldown(
                        experienceMemory.estimate(EXPERIENCE_FLANK_KEY, now), performanceMode);
            }
            return false;
        }

        @Override public void start() {
            until = level().getGameTime() + 18;
            getNavigation().moveTo(path, 1.15);
        }

        @Override public boolean canContinueToUse() {
            return opponent != null && opponent == getTarget() && opponent.isAlive()
                    && hasLineOfSight(opponent) && maneuver == planned
                    && level().getGameTime() < until && !getNavigation().isDone()
                    && (planned != Maneuver.FLANK || getHealth() / Math.max(1.0F, getMaxHealth()) >= 0.40);
        }

        @Override public void tick() {
            if (opponent != null && hasLineOfSight(opponent))
                getLookControl().setLookAt(opponent, 30.0F, 30.0F);
        }

        @Override public void stop() {
            long now = level().getGameTime();
            if (destination != null) {
                if (leaseHeld) maneuverLeases().release(destination.asLong(), getUUID());
                boolean arrived = position().distanceToSqr(Vec3.atBottomCenterOf(destination)) <= 2.25;
                if (arrived) {
                    routeArrivals++;
                    failedRouteMemory.invalidate(destination.asLong());
                    recordRouteOutcome(planned == Maneuver.FLANK ? EXPERIENCE_FLANK_KEY : EXPERIENCE_RETREAT_KEY,
                            true, now);
                } else {
                    // Target changes, visibility loss, survival preemption and timeouts
                    // are not evidence of impassable terrain.
                    routeInterrupted++;
                }
            }
            if (planned == Maneuver.FLANK) {
                var estimate = experienceMemory.estimate(EXPERIENCE_FLANK_KEY, now);
                nextFlankTick = now + HunterEncounterPolicy.flankCooldown(estimate, performanceMode);
            }
            getNavigation().stop();
            path = null;
            destination = null;
            opponent = null;
            planned = null;
            leaseHeld = false;
        }
    }

    private void recordRouteOutcome(long key, boolean success, long now) {
        if (performanceMode != SwarmPerformanceGovernorPolicy.Mode.CRITICAL)
            experienceMemory.recordVerifiedOutcome(key, success, now);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("PlayerHunterForm", hunterForm.ordinal());
        tag.putBoolean("PlayerHunterLeader", groupLeader);
        tag.putLong("PlayerHunterSurvivalReady", nextSurvivalTick);
        tag.putLong("PlayerHunterOffenseReady", nextOffenseTick);
        tag.putLong("PlayerHunterManeuverReady", nextManeuverTick);
        tag.putLong("PlayerHunterCrossbowReady", nextCrossbowShotTick);
        tag.putLong("PlayerHunterMaceReady", nextMaceStrikeTick);
        ListTag items = new ListTag();
        for (int i = 0; i < arsenal.getContainerSize(); i++) {
            ItemStack stack = arsenal.getItem(i);
            if (stack.isEmpty()) continue;
            CompoundTag entry = new CompoundTag();
            entry.putByte("Slot", (byte) i);
            entry.put("Stack", stack.save(registryAccess()));
            items.add(entry);
        }
        tag.put("PlayerHunterArsenal", items);
        saveTemporaryPosition(tag, "PlayerHunterWater", temporaryWaterPos, temporaryWaterExpiresAt);
        saveTemporaryPosition(tag, "PlayerHunterLava", temporaryLavaPos, temporaryLavaExpiresAt);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        hunterForm = decodeForm(tag.getInt("PlayerHunterForm"));
        if (!level().isClientSide) entityData.set(DATA_HUNTER_FORM, hunterForm.ordinal());
        applyFormPose(hunterForm);
        long now = level().getGameTime();
        nextSurvivalTick = boundedReadyTime(tag.getLong("PlayerHunterSurvivalReady"), now, 80);
        nextOffenseTick = boundedReadyTime(tag.getLong("PlayerHunterOffenseReady"), now, 70);
        nextManeuverTick = boundedReadyTime(tag.getLong("PlayerHunterManeuverReady"), now, 30);
        nextCrossbowShotTick = boundedReadyTime(tag.getLong("PlayerHunterCrossbowReady"), now, 20);
        nextMaceStrikeTick = boundedReadyTime(tag.getLong("PlayerHunterMaceReady"), now, 24);
        groupLeader = !tag.contains("PlayerHunterLeader") || tag.getBoolean("PlayerHunterLeader");
        arsenal.clearContent();
        ListTag items = tag.getList("PlayerHunterArsenal", CompoundTag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            CompoundTag entry = items.getCompound(i);
            int slot = entry.getByte("Slot");
            if (slot >= 0 && slot < arsenal.getContainerSize()) {
                ItemStack.parse(registryAccess(), entry.getCompound("Stack"))
                        .ifPresent(stack -> arsenal.setItem(slot, stack));
            }
        }
        temporaryWaterPos = readTemporaryPosition(tag, "PlayerHunterWater");
        temporaryWaterExpiresAt = tag.getLong("PlayerHunterWaterExpiry");
        temporaryLavaPos = readTemporaryPosition(tag, "PlayerHunterLava");
        temporaryLavaExpiresAt = tag.getLong("PlayerHunterLavaExpiry");
        refreshDimensions();
    }

    private static long boundedReadyTime(long stored, long now, int maximumDelay) {
        return Math.max(now, Math.min(stored, now + maximumDelay));
    }

    private void saveTemporaryPosition(CompoundTag tag, String key, BlockPos pos, long expiry) {
        if (pos == null) return;
        tag.putInt(key + "X", pos.getX());
        tag.putInt(key + "Y", pos.getY());
        tag.putInt(key + "Z", pos.getZ());
        tag.putLong(key + "Expiry", expiry);
    }

    private BlockPos readTemporaryPosition(CompoundTag tag, String key) {
        if (!tag.contains(key + "Expiry")) return null;
        return new BlockPos(tag.getInt(key + "X"), tag.getInt(key + "Y"), tag.getInt(key + "Z"));
    }
}
