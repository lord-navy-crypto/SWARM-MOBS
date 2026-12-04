package dev.swarmmobs.playerhunter;

import dev.swarmmobs.agent.SwarmAgentProfiles;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Decision;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Form;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Utility;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Weapon;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Threat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.DifficultyInstance;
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
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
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

import java.util.UUID;

/**
 * Rare elite hostile mob that borrows the existing Zombie swarm-navigation
 * bridge while running its own bounded player-style combat controller.
 */
public final class PlayerHunter extends Zombie implements RangedAttackMob {
    private static final int ARSENAL_SIZE = 12;
    private static final int BRAIN_INTERVAL_TICKS = 6;
    private static final int PICKUP_INTERVAL_TICKS = 20;
    private static final int COMMAND_INTERVAL_TICKS = 30;
    private static final double COMMAND_RADIUS = 20.0;

    private final SimpleContainer arsenal = new SimpleContainer(ARSENAL_SIZE);
    private Form hunterForm = Form.STANDARD;
    private boolean groupLeader = true;
    private long nextBrainTick;
    private long nextPickupTick;
    private long nextCommandTick;
    private BlockPos temporaryWaterPos;
    private long temporaryWaterExpiresAt = Long.MIN_VALUE;
    private BlockPos temporaryLavaPos;
    private long temporaryLavaExpiresAt = Long.MIN_VALUE;

    public PlayerHunter(EntityType<? extends Zombie> type, Level level) {
        super(type, level);
        setCanPickUpLoot(false);
        setCanBreakDoors(false);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 46.0)
                .add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.ATTACK_DAMAGE, 8.0)
                .add(Attributes.ARMOR, 8.0)
                .add(Attributes.ARMOR_TOUGHNESS, 2.0)
                .add(Attributes.FOLLOW_RANGE, 48.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.25);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        // This only becomes active while the tactical controller has selected a bow.
        goalSelector.addGoal(0, new RangedBowAttackGoal<>(this, 1.05, 20, 16.0F));
    }

    @Override
    protected boolean isSunSensitive() {
        return false;
    }

    @Override
    protected boolean convertsInWater() {
        return false;
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level,
            DifficultyInstance difficulty, MobSpawnType reason, SpawnGroupData groupData) {
        boolean firstInSpawnPack = groupData == null;
        SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, groupData);
        groupLeader = firstInSpawnPack;
        initializeCombatLoadout();
        return result;
    }

    @Override
    public EntityDimensions getDefaultDimensions(Pose pose) {
        Form currentForm = hunterForm;
        if (currentForm == null) return super.getDefaultDimensions(pose);
        return switch (currentForm) {
            case CROUCHED -> EntityDimensions.scalable(0.60F, 1.50F);
            case CRAWLING, SWIMMING -> EntityDimensions.scalable(0.60F, 0.60F);
            case SLIM -> EntityDimensions.scalable(0.38F, 1.80F);
            case STANDARD -> super.getDefaultDimensions(pose);
        };
    }

    /**
     * Attempts a collision-safe body-form change. Expanding into a ceiling or
     * wall is refused, so a form transition cannot deliberately suffocate the mob.
     */
    public boolean trySetForm(Form next) {
        if (next == null || next == hunterForm) return true;
        Form previous = hunterForm;
        hunterForm = next;
        refreshDimensions();
        if (!level().noCollision(this)) {
            hunterForm = previous;
            refreshDimensions();
            return false;
        }
        setPose(switch (next) {
            case CROUCHED -> Pose.CROUCHING;
            case CRAWLING, SWIMMING -> Pose.SWIMMING;
            case STANDARD, SLIM -> Pose.STANDING;
        });
        return true;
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
        // MLG timing is intentionally checked every tick; other decisions are staggered.
        if (fallDistance > 4.5F) {
            useWaterBucketForFall();
        }
        expireTemporaryFluids(now);

        if (now >= nextBrainTick) {
            nextBrainTick = now + BRAIN_INTERVAL_TICKS;
            updateAdaptiveForm();
            updateCombatBrain();
        }
        if (now >= nextPickupTick) {
            nextPickupTick = now + PICKUP_INTERVAL_TICKS;
            pickUpUsefulItems();
            equipStoredArmor();
        }
        if (now >= nextCommandTick) {
            nextCommandTick = now + COMMAND_INTERVAL_TICKS;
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

        storeItem(new ItemStack(Items.IRON_SWORD));
        storeItem(new ItemStack(Items.IRON_AXE));
        storeItem(new ItemStack(Items.BOW));
        storeItem(new ItemStack(Items.ARROW, 24));
        storeItem(PotionContents.createItemStack(Items.POTION, Potions.HEALING));
        storeItem(PotionContents.createItemStack(Items.SPLASH_POTION, Potions.SLOWNESS));
        if (random.nextFloat() < 0.62F) storeItem(new ItemStack(Items.ENDER_PEARL, 1 + random.nextInt(2)));
        if (random.nextFloat() < 0.45F) storeItem(new ItemStack(Items.WATER_BUCKET));
        if (random.nextFloat() < 0.28F) storeItem(new ItemStack(Items.LAVA_BUCKET));
        if (random.nextFloat() < 0.25F) storeItem(new ItemStack(Items.GOLDEN_APPLE));
    }

    private void updateAdaptiveForm() {
        Player target = getTarget() instanceof Player player ? player : null;
        Vec3 direction = target == null
                ? getLookAngle()
                : target.position().subtract(position());
        if (direction.horizontalDistanceSqr() < 1.0E-6) direction = getLookAngle();
        direction = new Vec3(direction.x, 0.0, direction.z).normalize();

        BlockPos ahead = BlockPos.containing(
                getX() + direction.x * 0.85,
                getY(),
                getZ() + direction.z * 0.85
        );
        boolean lowTunnel = level().getBlockState(ahead).isAir()
                && level().getBlockState(ahead.above()).blocksMotion();

        boolean narrow = false;
        if (direction.horizontalDistanceSqr() > 0.0) {
            Vec3 side = new Vec3(-direction.z, 0.0, direction.x);
            BlockPos left = BlockPos.containing(ahead.getX() + side.x, ahead.getY(), ahead.getZ() + side.z);
            BlockPos right = BlockPos.containing(ahead.getX() - side.x, ahead.getY(), ahead.getZ() - side.z);
            narrow = level().getBlockState(left).blocksMotion()
                    && level().getBlockState(right).blocksMotion();
        }

        Form desired = isInWaterOrBubble() ? Form.SWIMMING
                : lowTunnel ? Form.CRAWLING
                : narrow ? Form.SLIM
                : getTarget() instanceof Player player && player.isBlocking()
                    && distanceToSqr(player) <= 12.25 ? Form.CROUCHED
                    : Form.STANDARD;
        trySetForm(desired);
    }

    private void updateCombatBrain() {
        if (!(getTarget() instanceof Player target)
                || !target.isAlive() || target.isSpectator() || target.isCreative()) {
            if (isUsingItem() && getUsedItemHand() == InteractionHand.OFF_HAND) {
                stopUsingItem();
            }
            return;
        }

        double distance = distanceTo(target);
        ItemStack targetWeapon = target.getMainHandItem();
        boolean targetArmed = !targetWeapon.isEmpty();
        boolean targetRanged = targetWeapon.getItem() instanceof BowItem
                || targetWeapon.getItem() instanceof CrossbowItem
                || targetWeapon.is(Items.TRIDENT);
        boolean safeLavaTrap = isSafeLavaTrapCell(target.blockPosition());

        Decision decision = PlayerHunterTacticsPolicy.choose(new PlayerHunterTacticsPolicy.Context(
                distance,
                getHealth() / Math.max(1.0F, getMaxHealth()),
                target.isBlocking(),
                targetArmed,
                targetRanged,
                target.getY() > getY() + 2.0,
                isInWaterOrBubble(),
                isLowClearanceToward(target),
                isNarrowPassageToward(target),
                isOnFire(),
                fallDistance > 4.5F,
                hasLineOfSight(target),
                hasWeapon(Items.IRON_SWORD) || hasWeapon(Items.STONE_SWORD)
                        || getMainHandItem().getItem() instanceof SwordItem,
                hasWeapon(Items.IRON_AXE) || hasWeapon(Items.STONE_AXE)
                        || getMainHandItem().getItem() instanceof AxeItem,
                hasWeapon(Items.BOW) || getMainHandItem().getItem() instanceof BowItem,
                getOffhandItem().is(Items.SHIELD) || hasWeapon(Items.SHIELD),
                hasWeapon(Items.POTION),
                hasWeapon(Items.SPLASH_POTION),
                hasWeapon(Items.ENDER_PEARL),
                hasWeapon(Items.WATER_BUCKET),
                hasWeapon(Items.LAVA_BUCKET),
                safeLavaTrap,
                groupLeader
        ));

        switch (decision.weapon()) {
            case SWORD -> {
                if (hasWeapon(Items.IRON_SWORD)) switchWeapon(Items.IRON_SWORD);
                else if (hasWeapon(Items.STONE_SWORD)) switchWeapon(Items.STONE_SWORD);
            }
            case AXE -> {
                if (hasWeapon(Items.IRON_AXE)) switchWeapon(Items.IRON_AXE);
                else if (hasWeapon(Items.STONE_AXE)) switchWeapon(Items.STONE_AXE);
            }
            case BOW -> {
                if (hasWeapon(Items.BOW)) switchWeapon(Items.BOW);
            }
        }

        if (decision.raiseShield() && !getMainHandItem().is(Items.BOW)) {
            equipShieldIfNeeded();
            if (getOffhandItem().is(Items.SHIELD) && !isUsingItem()) {
                startUsingItem(InteractionHand.OFF_HAND);
            }
        } else if (isUsingItem() && getUsedItemHand() == InteractionHand.OFF_HAND) {
            stopUsingItem();
        }

        switch (decision.utility()) {
            case WATER_BUCKET -> useWaterBucketDefensively();
            case HEALING_POTION -> useHealingPotion();
            case ENDER_PEARL -> useEnderPearl(target);
            case LAVA_BUCKET -> useLavaBucketTrap(target);
            case SPLASH_POTION -> throwSplashPotion(target);
            case NONE -> { }
        }
    }

    private boolean isLowClearanceToward(Player target) {
        Vec3 direction = target.position().subtract(position()).normalize();
        BlockPos ahead = BlockPos.containing(
                getX() + direction.x * 0.9, getY(), getZ() + direction.z * 0.9);
        return level().getBlockState(ahead).isAir()
                && level().getBlockState(ahead.above()).blocksMotion();
    }

    private boolean isNarrowPassageToward(Player target) {
        Vec3 direction = target.position().subtract(position()).normalize();
        Vec3 side = new Vec3(-direction.z, 0.0, direction.x);
        BlockPos ahead = BlockPos.containing(
                getX() + direction.x * 0.9, getY(), getZ() + direction.z * 0.9);
        BlockPos left = BlockPos.containing(ahead.getX() + side.x, ahead.getY(), ahead.getZ() + side.z);
        BlockPos right = BlockPos.containing(ahead.getX() - side.x, ahead.getY(), ahead.getZ() - side.z);
        return level().getBlockState(left).blocksMotion()
                && level().getBlockState(right).blocksMotion();
    }

    private void switchWeapon(Item weapon) {
        if (getMainHandItem().is(weapon)) return;
        int slot = findItem(weapon);
        if (slot < 0) return;
        ItemStack current = getMainHandItem();
        if (!current.isEmpty() && !storeItem(current.copy())) return;
        ItemStack next = arsenal.removeItem(slot, 1);
        if (!next.isEmpty()) setItemSlot(EquipmentSlot.MAINHAND, next);
    }

    private void equipShieldIfNeeded() {
        if (getOffhandItem().is(Items.SHIELD)) return;
        int slot = findItem(Items.SHIELD);
        if (slot >= 0) setItemSlot(EquipmentSlot.OFFHAND, arsenal.removeItem(slot, 1));
    }

    private void useHealingPotion() {
        ItemStack potion = takeItem(Items.POTION);
        if (potion.isEmpty()) return;
        heal(Math.min(10.0F, getMaxHealth() - getHealth()));
        addEffect(new MobEffectInstance(MobEffects.REGENERATION, 160, 1));
        addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 0));
        playSound(SoundEvents.GENERIC_DRINK, 0.9F, 0.9F + random.nextFloat() * 0.2F);
        storeItem(new ItemStack(Items.GLASS_BOTTLE));
    }

    private void throwSplashPotion(Player target) {
        ItemStack potion = takeItem(Items.SPLASH_POTION);
        if (potion.isEmpty()) return;
        ThrownPotion projectile = new ThrownPotion(level(), this);
        projectile.setItem(potion);
        Vec3 aim = target.position().subtract(position());
        double horizontal = aim.horizontalDistance();
        projectile.shoot(aim.x, aim.y + horizontal * 0.18, aim.z, 0.78F, 4.0F);
        level().addFreshEntity(projectile);
        playSound(SoundEvents.SPLASH_POTION_THROW, 0.8F, 0.95F);
    }

    private void useEnderPearl(Player target) {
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
                return;
            }
        }
        storeItem(pearl);
    }

    private void useWaterBucketForFall() {
        if (hasWeapon(Items.WATER_BUCKET)) {
            useWaterBucketDefensively();
        }
    }

    private void useWaterBucketDefensively() {
        ItemStack waterBucket = takeItem(Items.WATER_BUCKET);
        if (waterBucket.isEmpty()) {
            clearFire();
            addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 100, 0));
            return;
        }

        BlockPos place = blockPosition();
        if (isSafeLavaTrapCell(place) && level().getBlockState(place).isAir()) {
            level().setBlock(place, Blocks.WATER.defaultBlockState(), 3);
            temporaryWaterPos = place.immutable();
            temporaryWaterExpiresAt = level().getGameTime() + 18;
        }
        clearFire();
        resetFallDistance();
        addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 120, 0));
        storeItem(new ItemStack(Items.BUCKET));
        playSound(SoundEvents.BUCKET_EMPTY, 0.8F, 1.0F);
    }

    private void useLavaBucketTrap(Player target) {
        if (temporaryLavaPos != null) return;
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
    private boolean isSafeLavaTrapCell(BlockPos pos) {
        if (!level().hasChunkAt(pos) || !level().getBlockState(pos).isAir()
                || !level().getBlockState(pos.below()).blocksMotion()) {
            return false;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (!level().getBlockState(pos.relative(direction)).blocksMotion()) return false;
        }
        return true;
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
        if (empty.isEmpty()) {
            storeItem(new ItemStack(filledBucket));
        } else {
            storeItem(new ItemStack(filledBucket));
        }
    }

    private void updateLeadership() {
        if (!groupLeader) {
            PlayerHunter leader = level().getEntitiesOfClass(PlayerHunter.class,
                    getBoundingBox().inflate(COMMAND_RADIUS),
                    other -> other != this && other.groupLeader && other.isAlive())
                    .stream().min((a, b) -> Double.compare(distanceToSqr(a), distanceToSqr(b)))
                    .orElse(null);
            if (leader == null) groupLeader = true;
        }

        if (!groupLeader || !(getTarget() instanceof Player target)
                || !target.isAlive() || target.isSpectator() || target.isCreative()) {
            return;
        }

        AABB area = getBoundingBox().inflate(COMMAND_RADIUS, 8.0, COMMAND_RADIUS);
        for (PathfinderMob ally : level().getEntitiesOfClass(PathfinderMob.class, area,
                candidate -> candidate != this && SwarmAgentProfiles.isSupported(candidate))) {
            if (ally.getTarget() == null || ally.getTarget() == target) {
                ally.setTarget(target);
            }
        }
    }

    private void pickUpUsefulItems() {
        AABB area = getBoundingBox().inflate(3.0, 1.5, 3.0);
        for (ItemEntity itemEntity : level().getEntitiesOfClass(ItemEntity.class, area,
                item -> item.isAlive() && isUsefulItem(item.getItem()))) {
            ItemStack ground = itemEntity.getItem();
            if (ground.isEmpty()) continue;
            ItemStack one = ground.copy();
            one.setCount(1);
            if (!storeItem(one)) continue;
            ground.shrink(1);
            itemEntity.setItem(ground);
            if (ground.isEmpty()) itemEntity.discard();
        }
    }

    private boolean isUsefulItem(ItemStack stack) {
        Item item = stack.getItem();
        return item instanceof ArmorItem || item instanceof SwordItem
                || item instanceof AxeItem || item instanceof BowItem
                || item instanceof CrossbowItem
                || stack.is(Items.SHIELD) || stack.is(Items.ARROW)
                || stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION)
                || stack.is(Items.ENDER_PEARL) || stack.is(Items.WATER_BUCKET)
                || stack.is(Items.LAVA_BUCKET) || stack.is(Items.GOLDEN_APPLE)
                || stack.is(Items.TRIDENT);
    }

    private void equipStoredArmor() {
        for (int i = 0; i < arsenal.getContainerSize(); i++) {
            ItemStack stack = arsenal.getItem(i);
            EquipmentSlot slot = armorSlot(stack);
            if (slot != null && getItemBySlot(slot).isEmpty()) {
                setItemSlot(slot, arsenal.removeItem(i, 1));
            }
        }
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
        return arsenal.addItem(stack.copy()).isEmpty();
    }

    @Override
    public void performRangedAttack(net.minecraft.world.entity.LivingEntity target, float velocity) {
        if (level().isClientSide || !getMainHandItem().is(Items.BOW)) return;
        ItemStack arrowStack = takeItem(Items.ARROW);
        if (arrowStack.isEmpty()) arrowStack = new ItemStack(Items.ARROW);
        AbstractArrow arrow = ProjectileUtil.getMobArrow(this, arrowStack, velocity, getMainHandItem());
        double dx = target.getX() - getX();
        double dy = target.getY(0.3333333333333333) - arrow.getY();
        double dz = target.getZ() - getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        arrow.shoot(dx, dy + horizontal * 0.2, dz, velocity,
                14 - level().getDifficulty().getId() * 4);
        playSound(SoundEvents.SKELETON_SHOOT, 1.0F, 0.95F + getRandom().nextFloat() * 0.1F);
        level().addFreshEntity(arrow);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("PlayerHunterForm", hunterForm.ordinal());
        tag.putBoolean("PlayerHunterLeader", groupLeader);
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
        int form = tag.getInt("PlayerHunterForm");
        Form[] forms = Form.values();
        hunterForm = form >= 0 && form < forms.length ? forms[form] : Form.STANDARD;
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
