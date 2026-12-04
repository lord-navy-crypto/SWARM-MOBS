package dev.swarmmobs.registry;
import dev.swarmmobs.SwarmMobs;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
public final class SwarmPlayerHunterItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SwarmMobs.MOD_ID);
    public static final DeferredItem<SpawnEggItem> PLAYER_HUNTER_SPAWN_EGG =
            ITEMS.register("player_hunter_spawn_egg", () -> new SpawnEggItem(
                    SwarmEntities.PLAYER_HUNTER.get(), 0x20283A, 0xB85B3D, new Item.Properties()));
    public static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.SPAWN_EGGS)) event.accept(PLAYER_HUNTER_SPAWN_EGG);
    }
    private SwarmPlayerHunterItems() {}
}
