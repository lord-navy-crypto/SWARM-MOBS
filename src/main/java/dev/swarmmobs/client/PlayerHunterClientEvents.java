package dev.swarmmobs.client;
import dev.swarmmobs.SwarmMobs;
import dev.swarmmobs.playerhunter.PlayerHunter;
import dev.swarmmobs.registry.SwarmEntities;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
@EventBusSubscriber(modid = SwarmMobs.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PlayerHunterClientEvents {
    private static ModelLayerLocation layer(String name) {
        return new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(SwarmMobs.MOD_ID, "player_hunter"), name);
    }
    private static final ModelLayerLocation BODY = layer("main"), INNER = layer("inner_armor"), OUTER = layer("outer_armor");
    @SubscribeEvent
    public static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(BODY, () -> LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0), 64, 32));
        event.registerLayerDefinition(INNER, () -> LayerDefinition.create(HumanoidModel.createMesh(new CubeDeformation(0.5F), 0), 64, 32));
        event.registerLayerDefinition(OUTER, () -> LayerDefinition.create(HumanoidModel.createMesh(new CubeDeformation(1.0F), 0), 64, 32));
    }
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SwarmEntities.PLAYER_HUNTER.get(), HunterRenderer::new);
    }
    private static final class HunterRenderer extends HumanoidMobRenderer<PlayerHunter, HumanoidModel<PlayerHunter>> {
        private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(SwarmMobs.MOD_ID, "textures/entity/player_hunter.png");
        HunterRenderer(EntityRendererProvider.Context context) {
            super(context, new HumanoidModel<>(context.bakeLayer(BODY)), 0.5F);
            addLayer(new HumanoidArmorLayer<>(this, new HumanoidModel<>(context.bakeLayer(INNER)),
                new HumanoidModel<>(context.bakeLayer(OUTER)), context.getModelManager()));
        }
        @Override public ResourceLocation getTextureLocation(PlayerHunter entity) { return TEXTURE; }
    }
    private PlayerHunterClientEvents() {}
}
