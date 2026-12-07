package dev.swarmmobs.gametest;
import dev.swarmmobs.SwarmMobs;
import dev.swarmmobs.agent.SwarmAgentProfiles;
import dev.swarmmobs.playerhunter.PlayerHunter;
import dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.Form;
import dev.swarmmobs.registry.SwarmEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
public final class PlayerHunterGameTests {
    private static final String TEMPLATE = "empty5x4x5";
    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 20)
    public static void searchArrivalIncludesElevation(GameTestHelper helper) {
        var spider = helper.spawn(EntityType.SPIDER, new BlockPos(2, 1, 2));
        var state = spider.getData(dev.swarmmobs.data.SwarmAttachments.AGENT_STATE.get());
        var id = java.util.UUID.randomUUID();
        long tick = helper.getLevel().getGameTime();
        state.rememberTarget(new dev.swarmmobs.algorithm.TargetObservation(id, tick,
                spider.getX(), spider.getY() + 16, spider.getZ(), 1, 0, 0, 0), false);
        state.updateLocalPlan(0, 0, dev.swarmmobs.agent.SwarmRole.CHASER,
                dev.swarmmobs.agent.SwarmBehaviorMode.SEARCH, 4,
                spider.getX(), spider.getZ(), 0, 0, 0, 0);
        var approach = new dev.swarmmobs.goal.SwarmApproachGoal(spider);
        if (!approach.canUse()) { helper.fail("Search stopped below destination"); return; }
        state.rememberTarget(new dev.swarmmobs.algorithm.TargetObservation(id, tick,
                spider.getX(), spider.getY(), spider.getZ(), 1, 0, 0, 0), false);
        if (approach.canUse()) { helper.fail("Search continued after arrival"); return; }
        helper.succeed();
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 20)
    public static void ignitedCreeperRejectsSearchMovement(GameTestHelper helper) {
        var creeper = helper.spawn(EntityType.CREEPER, new BlockPos(2, 1, 2));
        var state = creeper.getData(dev.swarmmobs.data.SwarmAttachments.AGENT_STATE.get());
        state.rememberTarget(java.util.UUID.randomUUID(), helper.getLevel().getGameTime(), false);
        state.updateLocalPlan(0, 0, dev.swarmmobs.agent.SwarmRole.CHASER,
                dev.swarmmobs.agent.SwarmBehaviorMode.SEARCH, 4,
                creeper.getX() + 8, creeper.getZ(), 0, 0, 0, 0);
        var approach = new dev.swarmmobs.goal.SwarmApproachGoal(creeper);
        if (!approach.canUse()) { helper.fail("Search fixture invalid"); return; }
        creeper.ignite();
        if (approach.canUse() || approach.canContinueToUse()) {
            helper.fail("Ignited creeper still accepts swarm movement"); return;
        }
        helper.succeed();
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 20)
    public static void nativeSpeciesRejectStaleSwarmMovement(GameTestHelper helper) {
        var mobs = java.util.List.of(
                helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 1, 1)),
                helper.spawn(EntityType.SKELETON, new BlockPos(3, 1, 1)),
                helper.spawn(EntityType.SPIDER, new BlockPos(1, 1, 3)),
                helper.spawn(EntityType.CREEPER, new BlockPos(3, 1, 3)));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var pig = helper.spawn(EntityType.PIG, new BlockPos(2, 1, 2));
        for (var mob : mobs) {
            var state = mob.getData(dev.swarmmobs.data.SwarmAttachments.AGENT_STATE.get());
            state.rememberTarget(java.util.UUID.randomUUID(), helper.getLevel().getGameTime(), false);
            state.updateLocalPlan(0, 0, dev.swarmmobs.agent.SwarmRole.CHASER,
                    dev.swarmmobs.agent.SwarmBehaviorMode.SEARCH, 4,
                    mob.getX() + 8, mob.getZ(), 0, 0, 0, 0);
            var approach = new dev.swarmmobs.goal.SwarmApproachGoal(mob);
            mob.setTarget(null);
            if (!approach.canUse()) { helper.fail("Search fixture invalid: " + mob); return; }
            mob.setTarget(player);
            if (approach.canUse()) { helper.fail("Stale player route: " + mob); return; }
            mob.setTarget(pig);
            if (approach.canUse()) { helper.fail("Native encounter overridden: " + mob); return; }
            mob.setTarget(null);
            mob.setNoAi(true);
            if (approach.canUse()) { helper.fail("NoAI mob accepted movement: " + mob); return; }
        }
        helper.succeed();
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 20)
    public static void nativeMobGoalRegistrationIsIdempotent(GameTestHelper helper) {
        var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        var event = new net.neoforged.neoforge.event.entity.EntityJoinLevelEvent(zombie, helper.getLevel());
        dev.swarmmobs.event.SwarmMobEvents.onEntityJoin(event);
        dev.swarmmobs.event.SwarmMobEvents.onEntityJoin(event);
        long count = zombie.goalSelector.getAvailableGoals().stream()
                .filter(w -> w.getGoal() instanceof dev.swarmmobs.goal.SwarmApproachGoal).count();
        if (count != 1) { helper.fail("Duplicate swarm approach goals: " + count); return; }
        helper.succeed();
    }
    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 20)
    public static void socialCommunicationRejectsInvalidRange(GameTestHelper helper) {
        if (!dev.swarmmobs.algorithm.SwarmCommunicationPolicy.withinRange(25, 5)
                || dev.swarmmobs.algorithm.SwarmCommunicationPolicy.withinRange(-1, 5)
                || dev.swarmmobs.algorithm.SwarmCommunicationPolicy.withinRange(1, Double.POSITIVE_INFINITY)
                || dev.swarmmobs.algorithm.SwarmCommunicationPolicy.withinRange(Double.NaN, 5)
                || dev.swarmmobs.algorithm.SwarmCommunicationPolicy.withinRange(26, 5)) {
            helper.fail("Invalid communication range accepted"); return;
        }
        helper.succeed();
    }
    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 20)
    public static void socialDeliveryRotatesSpeciesUnderSmallBudget(GameTestHelper helper) {
        var input = java.util.List.of(0, 1, 2, 3, 4);
        var seen = new java.util.HashSet<Integer>();
        for (int round = 0; round < 5; round++) {
            var selected = dev.swarmmobs.agent.SwarmSocialDelivery.balanced(input, n -> n, 2, round);
            if (selected.size() != 2) { helper.fail("Delivery exceeded budget"); return; }
            seen.addAll(selected);
        }
        if (!seen.containsAll(input)) { helper.fail("Species excluded by small budget"); return; }
        helper.succeed();
    }
    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 20)
    public static void hunterSocialDeliveryRotatesMembers(GameTestHelper helper) {
        var input = java.util.stream.IntStream.range(0, 25).boxed().toList();
        var seen = new java.util.HashSet<Integer>();
        for (int round = 0; round < 25; round++) {
            var selected = dev.swarmmobs.agent.SwarmSocialDelivery.balanced(input, n -> n < 24, 4, round);
            if (selected.size() != 4 || !selected.contains(24)) {
                helper.fail("Rotating delivery lost species coverage"); return;
            }
            seen.addAll(selected);
        }
        if (seen.size() != input.size()) { helper.fail("Some members never receive messages"); return; }
        helper.succeed();
    }
    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 20)
    public static void hunterSocialDeliveryIncludesEverySpecies(GameTestHelper helper) {
        var input = new java.util.ArrayList<net.minecraft.world.entity.EntityType<?>>();
        for (int i = 0; i < 20; i++) input.add(EntityType.ZOMBIE);
        input.add(EntityType.SKELETON);
        input.add(EntityType.SPIDER);
        input.add(EntityType.CREEPER);
        input.add(SwarmEntities.PLAYER_HUNTER.get());
        var selected = dev.swarmmobs.agent.SwarmSocialDelivery.balanced(input, type -> type, 12);
        if (selected.size() != 12 || !selected.containsAll(input)
                || !selected.equals(dev.swarmmobs.agent.SwarmSocialDelivery.balanced(input, type -> type, 12))
                || !dev.swarmmobs.agent.SwarmSocialDelivery.balanced(input, type -> type, 0).isEmpty()) {
            helper.fail("Mixed species message delivery lost members or exceeded its budget"); return;
        }
        helper.succeed();
    }
    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 20)
    public static void hunterCommandRejectsInvalidReports(GameTestHelper helper) {
        if (!dev.swarmmobs.playerhunter.HunterCommandSystem.eligible(true, true, true, true, 5, 20)
                || dev.swarmmobs.playerhunter.HunterCommandSystem.eligible(false, true, true, true, 5, 20)
                || dev.swarmmobs.playerhunter.HunterCommandSystem.eligible(true, false, true, true, 5, 20)
                || dev.swarmmobs.playerhunter.HunterCommandSystem.eligible(true, true, false, true, 5, 20)
                || dev.swarmmobs.playerhunter.HunterCommandSystem.eligible(true, true, true, false, 5, 20)
                || dev.swarmmobs.playerhunter.HunterCommandSystem.eligible(true, true, true, true, 21, 20)) {
            helper.fail("Invalid hunter command accepted"); return;
        }
        helper.succeed();
    }
    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 20)
    public static void hunterEncounterRolesAreStable(GameTestHelper helper) {
        var a = new java.util.UUID(0, 1);
        var b = new java.util.UUID(0, 2);
        var c = new java.util.UUID(0, 3);
        var members = java.util.List.of(
                new dev.swarmmobs.playerhunter.HunterEncounterPolicy.Member(a, true, true, 0.2),
                new dev.swarmmobs.playerhunter.HunterEncounterPolicy.Member(b, true, true, 0.9),
                new dev.swarmmobs.playerhunter.HunterEncounterPolicy.Member(c, true, true, 0.8));
        var roles = dev.swarmmobs.playerhunter.HunterEncounterPolicy.assign(members);
        var reversed = new java.util.ArrayList<>(members);
        java.util.Collections.reverse(reversed);
        if (!roles.equals(dev.swarmmobs.playerhunter.HunterEncounterPolicy.assign(reversed))
                || roles.get(0).role() != dev.swarmmobs.playerhunter.HunterEncounterPolicy.Role.RECOVER
                || roles.get(1).role() != dev.swarmmobs.playerhunter.HunterEncounterPolicy.Role.LEADER
                || roles.get(2).role() != dev.swarmmobs.playerhunter.HunterEncounterPolicy.Role.RANGED) {
            helper.fail("Encounter role allocation is unstable"); return;
        }
        helper.succeed();
    }
    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 20)
    public static void hunterWeaponCommitmentProtectsAttack(GameTestHelper helper) {
        var hunter = helper.spawn(SwarmEntities.PLAYER_HUNTER.get(), new BlockPos(2, 1, 2));
        if (hunter.getMaxHealth() != 56.0F
                || dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.canChangeWeapon(10, 40, false, false)
                || dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.canChangeWeapon(50, 40, false, true)
                || !dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.canChangeWeapon(10, 40, true, false)
                || !dev.swarmmobs.playerhunter.PlayerHunterTacticsPolicy.canChangeWeapon(40, 40, false, false)) {
            helper.fail("Elite attributes or weapon commitment regression"); return;
        }
        helper.succeed();
    }
    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 40)
    public static void playerHunterRealSummonUsesIndependentSpawn(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 1, 2));
        var source = level.getServer().createCommandSourceStack().withLevel(level).withPermission(4);
        level.getServer().getCommands().performPrefixedCommand(source,
                "summon swarmmobs:player_hunter " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
        var hunters = level.getEntitiesOfClass(PlayerHunter.class, new net.minecraft.world.phys.AABB(pos).inflate(2));
        if (hunters.size() != 1 || hunters.get(0).getMainHandItem().isEmpty()) {
            helper.fail("Actual summon failed to initialize independent hunter"); return;
        }
        helper.succeed();
    }
    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 30)
    public static void playerHunterRegistersAsEliteSwarmAgentAndMorphsSafely(GameTestHelper helper) {
        PlayerHunter hunter = helper.spawn(SwarmEntities.PLAYER_HUNTER.get(), new BlockPos(2, 1, 2));
        if (!SwarmAgentProfiles.isSupported(hunter)) {
            helper.fail("Player Hunter was not admitted to the heterogeneous Swarm AI"); return;
        }
        if (hunter.getMaxHealth() < 40.0F) {
            helper.fail("Player Hunter did not receive its elite health attributes"); return;
        }
        if (!hunter.trySetForm(Form.CRAWLING) || hunter.getBbHeight() > 0.7F) {
            helper.fail("Player Hunter could not safely enter its low-profile crawl form"); return;
        }
        if (!hunter.trySetForm(Form.STANDARD) || hunter.getBbHeight() < 1.8F) {
            helper.fail("Player Hunter could not safely restore its standard hitbox"); return;
        }
        if (hunter.getDefaultDimensions(Pose.STANDING).width() < 0.5F) {
            helper.fail("Player Hunter default dimensions are unexpectedly narrow"); return;
        }
        helper.succeed();
    }
    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 40)
    public static void fullArsenalPreservesEquipmentAndHealsWithoutTarget(GameTestHelper helper) {
        PlayerHunter hunter = helper.spawn(SwarmEntities.PLAYER_HUNTER.get(), new BlockPos(2, 1, 2));
        hunter.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        hunter.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        CompoundTag state = new CompoundTag();
        hunter.addAdditionalSaveData(state);
        ListTag items = new ListTag();
        for (int i = 0; i < 12; i++) {
            ItemStack stack = switch (i) {
                case 0 -> new ItemStack(Items.TOTEM_OF_UNDYING);
                case 1 -> PotionContents.createItemStack(Items.POTION, Potions.HEALING);
                case 2 -> new ItemStack(Items.DIAMOND_HELMET);
                default -> new ItemStack(Items.STONE_SWORD);
            };
            CompoundTag entry = new CompoundTag();
            entry.putByte("Slot", (byte) i);
            entry.put("Stack", stack.save(hunter.registryAccess()));
            items.add(entry);
        }
        state.put("PlayerHunterArsenal", items);
        hunter.readAdditionalSaveData(state);
        hunter.setNoAi(false);
        hunter.setHealth(10.0F);
        hunter.setTarget(null);
        helper.runAfterDelay(12, () -> {
            if (!hunter.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) {
                helper.fail("Hunter could not swap shield for a totem in a full arsenal"); return;
            }
            if (hunter.getHealth() <= 10.0F) {
                helper.fail("Hunter failed to use its healing potion without a combat target"); return;
            }
            if (!hunter.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIAMOND_HELMET)) {
                helper.fail("Hunter could not upgrade armor in its full arsenal"); return;
            }
            CompoundTag result = new CompoundTag();
            hunter.addAdditionalSaveData(result);
            ListTag remaining = result.getList("PlayerHunterArsenal", CompoundTag.TAG_COMPOUND);
            int shields = 0;
            int helmets = 0;
            int potions = 0;
            for (int i = 0; i < remaining.size(); i++) {
                ItemStack stack = ItemStack.parse(hunter.registryAccess(),
                        remaining.getCompound(i).getCompound("Stack")).orElse(ItemStack.EMPTY);
                if (stack.is(Items.SHIELD)) shields += stack.getCount();
                if (stack.is(Items.IRON_HELMET)) helmets += stack.getCount();
                if (stack.is(Items.POTION)) potions += stack.getCount();
            }
            if (shields != 1 || helmets != 1 || potions != 0) {
                helper.fail("Equipment swap duplicated/lost gear or failed to consume the potion"); return;
            }
            helper.succeed();
        });
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 40)
    public static void formAndCooldownSurviveSaveAndBlockedExpansion(GameTestHelper helper) {
        PlayerHunter hunter = helper.spawn(SwarmEntities.PLAYER_HUNTER.get(), new BlockPos(2, 1, 2));
        hunter.setNoAi(true);
        if (!hunter.trySetForm(Form.CRAWLING)) {
            helper.fail("Could not enter crawl form"); return;
        }
        CompoundTag state = new CompoundTag();
        hunter.addAdditionalSaveData(state);
        long readyAt = hunter.level().getGameTime() + 35;
        state.putLong("PlayerHunterSurvivalReady", readyAt);
        if (!hunter.trySetForm(Form.STANDARD)) {
            helper.fail("Could not stand in a clear cell"); return;
        }
        hunter.readAdditionalSaveData(state);
        if (hunter.getHunterForm() != Form.CRAWLING || hunter.getPose() != Pose.SWIMMING
                || hunter.getBbHeight() > 0.7F) {
            helper.fail("Saved crawl state did not restore pose and hitbox"); return;
        }
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.STONE);
        if (hunter.trySetForm(Form.STANDARD) || hunter.getHunterForm() != Form.CRAWLING) {
            helper.fail("Hunter expanded into a solid ceiling"); return;
        }
        CompoundTag after = new CompoundTag();
        hunter.addAdditionalSaveData(after);
        if (after.getLong("PlayerHunterSurvivalReady") != readyAt) {
            helper.fail("Survival cooldown was reset by loading"); return;
        }
        helper.succeed();
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 40)
    public static void crossbowAmmoAndDurabilityRequireAnActualVisibleShot(GameTestHelper helper) {
        PlayerHunter hunter = helper.spawn(SwarmEntities.PLAYER_HUNTER.get(), new BlockPos(1, 1, 2));
        hunter.setNoAi(true);
        hunter.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        CompoundTag state = new CompoundTag();
        hunter.addAdditionalSaveData(state);
        ListTag items = new ListTag();
        CompoundTag entry = new CompoundTag();
        entry.putByte("Slot", (byte) 0);
        entry.put("Stack", new ItemStack(Items.ARROW, 2).save(hunter.registryAccess()));
        items.add(entry);
        state.put("PlayerHunterArsenal", items);
        hunter.readAdditionalSaveData(state);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        Vec3 target = helper.absoluteVec(new Vec3(3.5, 1.0, 2.5));
        player.setPos(target.x, target.y, target.z);
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.STONE);
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.STONE);
        if (hunter.hasLineOfSight(player)) {
            helper.fail("Crossbow fixture does not block visibility"); return;
        }
        hunter.performRangedAttack(player, 3.15F);
        if (countArrows(hunter) != 2 || hunter.getMainHandItem().getDamageValue() != 0) {
            helper.fail("Uncharged shot consumed ammo or durability"); return;
        }
        if (!hunter.tryLoadHeldCrossbow() || !CrossbowItem.isCharged(hunter.getMainHandItem())
                || countArrows(hunter) != 1 || hunter.getMainHandItem().getDamageValue() != 0) {
            helper.fail("Native loading did not transfer exactly one arrow into the crossbow"); return;
        }
        if (hunter.tryLoadHeldCrossbow() || countArrows(hunter) != 1) {
            helper.fail("A charged crossbow could be loaded again"); return;
        }
        CompoundTag loadedState = new CompoundTag();
        hunter.addAdditionalSaveData(loadedState);
        hunter.readAdditionalSaveData(loadedState);
        hunter.performRangedAttack(player, 3.15F);
        if (countArrows(hunter) != 1 || !CrossbowItem.isCharged(hunter.getMainHandItem())
                || hunter.getMainHandItem().getDamageValue() != 0) {
            helper.fail("A blocked crossbow shot lost its loaded projectile or durability"); return;
        }
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.AIR);
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.AIR);
        if (!hunter.hasLineOfSight(player)) {
            helper.fail("Crossbow fixture does not provide a clear sight line"); return;
        }
        hunter.performRangedAttack(player, 3.15F);
        if (countArrows(hunter) != 1 || CrossbowItem.isCharged(hunter.getMainHandItem())
                || hunter.getMainHandItem().getDamageValue() != 1) {
            helper.fail("Visible crossbow shot did not empty the loaded chamber and consume one durability"); return;
        }
        helper.succeed();
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 40)
    public static void spareTridentTransfersToRecoverableProjectile(GameTestHelper helper) {
        PlayerHunter hunter = helper.spawn(SwarmEntities.PLAYER_HUNTER.get(), new BlockPos(0, 1, 0));
        hunter.setNoAi(true);
        hunter.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        CompoundTag state = new CompoundTag();
        hunter.addAdditionalSaveData(state);
        ListTag items = new ListTag();
        CompoundTag entry = new CompoundTag();
        entry.putByte("Slot", (byte) 0);
        entry.put("Stack", new ItemStack(Items.TRIDENT).save(hunter.registryAccess()));
        items.add(entry);
        state.put("PlayerHunterArsenal", items);
        hunter.readAdditionalSaveData(state);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        Vec3 close = helper.absoluteVec(new Vec3(3.5, 1, 1.5));
        player.setPos(close.x, close.y, close.z);
        if (hunter.tryThrowStoredTrident(player)) {
            helper.fail("Hunter threw its spear at close range"); return;
        }
        // Use a real server-side living target for the projectile-transfer
        // assertion; the mock-player fixture is retained above for the
        // close-range rejection check.
        Vec3 far = helper.absoluteVec(new Vec3(4.5, 3.5, 4.5));
        var farTarget = helper.spawn(EntityType.PIG, new BlockPos(4, 3, 4));
        farTarget.setNoAi(true);
        farTarget.setPos(far.x, far.y, far.z);
        for (int x = 0; x < 5; x++) {
            for (int y = 1; y <= 4; y++) {
                for (int z = 0; z < 5; z++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
        double targetDistance = hunter.distanceToSqr(farTarget);
        if (!hunter.hasLineOfSight(farTarget) || targetDistance < 36.0 || targetDistance > 256.0) {
            helper.fail("Trident fixture must provide a visible living target inside the supported 6-16 block range; distanceSqr="
                    + targetDistance + ", visible=" + hunter.hasLineOfSight(farTarget)); return;
        }
        if (!hunter.tryThrowStoredTrident(farTarget)) {
            helper.fail("Hunter failed to transfer spare spear into a visible projectile; distanceSqr="
                    + targetDistance + ", visible=" + hunter.hasLineOfSight(farTarget)); return;
        }
        if (hunter.tryThrowStoredTrident(farTarget)) {
            helper.fail("Hunter duplicated its single stored spear"); return;
        }
        var spears = helper.getLevel().getEntitiesOfClass(ThrownTrident.class,
                hunter.getBoundingBox().inflate(16), spear -> spear.getOwner() == hunter);
        if (spears.size() != 1 || spears.get(0).pickup != AbstractArrow.Pickup.ALLOWED
                || spears.get(0).getWeaponItem().getDamageValue() != 1
                || !hunter.getMainHandItem().is(Items.IRON_SWORD)) {
            helper.fail("Thrown spear did not preserve ownership, wear, pickup or backup weapon"); return;
        }
        helper.succeed();
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 40)
    public static void enchantedCrossbowUsesNativeMultishotAndQuickCharge(GameTestHelper helper) {
        PlayerHunter hunter = helper.spawn(SwarmEntities.PLAYER_HUNTER.get(), new BlockPos(2, 1, 2));
        hunter.setNoAi(true);
        ItemStack crossbow = new ItemStack(Items.CROSSBOW);
        int unenchantedTime = CrossbowItem.getChargeDuration(crossbow, hunter);
        var enchantments = hunter.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        crossbow.enchant(enchantments.getHolderOrThrow(Enchantments.MULTISHOT), 1);
        crossbow.enchant(enchantments.getHolderOrThrow(Enchantments.QUICK_CHARGE), 2);
        hunter.setItemSlot(EquipmentSlot.MAINHAND, crossbow);
        CompoundTag state = new CompoundTag();
        hunter.addAdditionalSaveData(state);
        ListTag items = new ListTag();
        CompoundTag entry = new CompoundTag();
        entry.putByte("Slot", (byte) 0);
        entry.put("Stack", new ItemStack(Items.ARROW).save(hunter.registryAccess()));
        items.add(entry);
        state.put("PlayerHunterArsenal", items);
        hunter.readAdditionalSaveData(state);
        if (CrossbowItem.getChargeDuration(hunter.getMainHandItem(), hunter) >= unenchantedTime
                || !hunter.tryLoadHeldCrossbow()) {
            helper.fail("Quick Charge or native enchanted load failed"); return;
        }
        ChargedProjectiles loaded = hunter.getMainHandItem().get(DataComponents.CHARGED_PROJECTILES);
        if (loaded == null || loaded.getItems().size() != 3 || countArrows(hunter) != 0
                || hunter.tryLoadHeldCrossbow()) {
            helper.fail("Multishot did not form three native projectiles from one reserved arrow"); return;
        }
        helper.succeed();
    }

    @PrefixGameTestTemplate(false)
    @GameTest(batch = "player_hunter_runtime", templateNamespace = SwarmMobs.MOD_ID,
            template = TEMPLATE, timeoutTicks = 40)
    public static void descendingMaceStrikeRequiresRealFallAndAmplifiesDamage(GameTestHelper helper) {
        PlayerHunter hunter = helper.spawn(SwarmEntities.PLAYER_HUNTER.get(), new BlockPos(2, 2, 2));
        hunter.setNoAi(true);
        hunter.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.MACE));
        var normal = helper.spawn(EntityType.PIG, new BlockPos(1, 1, 2));
        var descending = helper.spawn(EntityType.PIG, new BlockPos(3, 1, 2));
        for (var pig : new net.minecraft.world.entity.animal.Pig[]{normal, descending}) {
            pig.setNoAi(true);
            pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100.0);
            pig.setHealth(100.0F);
        }
        hunter.fallDistance = 0;
        hunter.setDeltaMovement(0, -0.3, 0);
        if (hunter.tryDescendingMaceStrike(descending)) {
            helper.fail("Mace strike was triggered without accumulated fall distance"); return;
        }
        if (!hunter.doHurtTarget(normal)) {
            helper.fail("Baseline melee hit failed"); return;
        }
        float normalDamage = 100 - normal.getHealth();
        hunter.fallDistance = 4.0F;
        hunter.setDeltaMovement(0, -0.3, 0);
        hunter.setOnGround(false);
        if (!MaceItem.canSmashAttack(hunter)) {
            helper.fail("Mace fixture did not enter vanilla's real falling-smash state"); return;
        }
        if (!hunter.tryDescendingMaceStrike(descending) || hunter.fallDistance != 0
                || 100 - descending.getHealth() <= normalDamage) {
            helper.fail("Descending strike did not apply vanilla MaceItem bonus damage and reset fall distance on hit; "
                    + "normalDamage=" + normalDamage + ", smashDamage=" + (100 - descending.getHealth())); return;
        }
        helper.succeed();
    }

    private static int countArrows(PlayerHunter hunter) {
        CompoundTag state = new CompoundTag();
        hunter.addAdditionalSaveData(state);
        ListTag items = state.getList("PlayerHunterArsenal", CompoundTag.TAG_COMPOUND);
        int count = 0;
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = ItemStack.parse(hunter.registryAccess(),
                    items.getCompound(i).getCompound("Stack")).orElse(ItemStack.EMPTY);
            if (stack.is(Items.ARROW)) count += stack.getCount();
        }
        return count;
    }

    private PlayerHunterGameTests() {}
}
