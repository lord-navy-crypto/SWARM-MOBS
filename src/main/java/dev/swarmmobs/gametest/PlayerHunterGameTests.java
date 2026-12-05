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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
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
            helper.fail("A blocked crossbow shot consumed ammo or durability"); return;
        }
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.AIR);
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.AIR);
        if (!hunter.hasLineOfSight(player)) {
            helper.fail("Crossbow fixture does not provide a clear sight line"); return;
        }
        hunter.performRangedAttack(player, 3.15F);
        if (countArrows(hunter) != 1 || hunter.getMainHandItem().getDamageValue() != 1) {
            helper.fail("Visible crossbow shot did not consume exactly one arrow and one durability"); return;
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
