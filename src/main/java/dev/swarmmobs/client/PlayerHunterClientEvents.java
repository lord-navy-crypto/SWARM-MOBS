package dev.swarmmobs.client;
import dev.swarmmobs.SwarmMobs;
import dev.swarmmobs.registry.SwarmEntities;
import net.minecraft.client.renderer.entity.ZombieRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
@EventBusSubscriber(modid = SwarmMobs.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PlayerHunterClientEvents {
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SwarmEntities.PLAYER_HUNTER.get(), ZombieRenderer::new);
    }
    private PlayerHunterClientEvents() {}
}
