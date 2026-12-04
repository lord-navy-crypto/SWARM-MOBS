package dev.swarmmobs.registry;
import dev.swarmmobs.SwarmMobs;
import dev.swarmmobs.playerhunter.PlayerHunter;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.function.Supplier;
public final class SwarmEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, SwarmMobs.MOD_ID);
    public static final Supplier<EntityType<PlayerHunter>> PLAYER_HUNTER =
            ENTITY_TYPES.register("player_hunter", () -> EntityType.Builder
                    .of(PlayerHunter::new, MobCategory.MONSTER)
                    .sized(0.6F, 1.95F).clientTrackingRange(8).updateInterval(2)
                    .build("player_hunter"));
    private SwarmEntities() {}
}
