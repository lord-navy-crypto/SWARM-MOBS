package dev.swarmmobs;

import dev.swarmmobs.bee.BeeHiveEvents;
import dev.swarmmobs.herd.HerdEvents;
import dev.swarmmobs.herd.HerdSocialMemory;
import dev.swarmmobs.herd.HerdAlertMemory;
import dev.swarmmobs.herd.HerdDefenseEvents;
import dev.swarmmobs.bee.BeeColonyEvents;
import dev.swarmmobs.bee.BeeFlowerEvents;
import dev.swarmmobs.command.SwarmCommands;
import dev.swarmmobs.debug.ServerTickSampler;
import dev.swarmmobs.config.SwarmConfig;
import dev.swarmmobs.data.SwarmAttachments;
import dev.swarmmobs.event.SwarmMobEvents;
import dev.swarmmobs.ai.SwarmAiAutoUpdateService;
import dev.swarmmobs.ai.SwarmAiRuntimeLifecycle;
import dev.swarmmobs.gametest.SwarmGameTestRegistration;
import dev.swarmmobs.network.SwarmControlNetwork;
import dev.swarmmobs.registry.SwarmNestBlocks;
import dev.swarmmobs.registry.SwarmNestBlockEntities;
import dev.swarmmobs.registry.SwarmNestItems;
import dev.swarmmobs.registry.SwarmEntities;
import dev.swarmmobs.registry.SwarmPlayerHunterItems;
import dev.swarmmobs.registry.SwarmPlayerHunterRegistration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

@Mod(SwarmMobs.MOD_ID)
public final class SwarmMobs {
    public static final String MOD_ID = "swarmmobs";
    public static final Logger LOGGER = LogUtils.getLogger();

    public SwarmMobs(IEventBus modBus, ModContainer modContainer) {
        SwarmAttachments.ATTACHMENT_TYPES.register(modBus);
        SwarmNestBlocks.BLOCKS.register(modBus);
        SwarmNestBlockEntities.TYPES.register(modBus);
        SwarmNestItems.ITEMS.register(modBus);
        SwarmEntities.ENTITY_TYPES.register(modBus);
        SwarmPlayerHunterItems.ITEMS.register(modBus);
        modBus.addListener(SwarmPlayerHunterItems::addToCreativeTab);
        modBus.addListener(SwarmPlayerHunterRegistration::registerAttributes);
        modBus.addListener(SwarmPlayerHunterRegistration::registerSpawnPlacements);
        modBus.addListener(SwarmGameTestRegistration::register);
        modBus.addListener(SwarmControlNetwork::register);
        modContainer.registerConfig(ModConfig.Type.SERVER, SwarmConfig.SPEC);

        NeoForge.EVENT_BUS.addListener(SwarmMobEvents::onEntityJoin);
        NeoForge.EVENT_BUS.addListener(HerdEvents::onEntityJoin);
        NeoForge.EVENT_BUS.addListener(HerdDefenseEvents::onDamage);
        NeoForge.EVENT_BUS.addListener(HerdSocialMemory::onDamage);
        NeoForge.EVENT_BUS.addListener(HerdAlertMemory::onDamage);
        NeoForge.EVENT_BUS.addListener(HerdAlertMemory::onEntityTick);
        NeoForge.EVENT_BUS.addListener(SwarmMobEvents::onEntityTick);
        NeoForge.EVENT_BUS.addListener(SwarmAiAutoUpdateService::onServerTick);
        NeoForge.EVENT_BUS.addListener(SwarmAiRuntimeLifecycle::onServerStopping);
        NeoForge.EVENT_BUS.addListener(BeeHiveEvents::onEntityTick);
        NeoForge.EVENT_BUS.addListener(BeeColonyEvents::onEntityTick);
        NeoForge.EVENT_BUS.addListener(BeeFlowerEvents::onEntityTick);
        NeoForge.EVENT_BUS.addListener(SwarmCommands::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(ServerTickSampler::onPre);
        NeoForge.EVENT_BUS.addListener(ServerTickSampler::onPost);

        LOGGER.info("Swarm Mobs {} initialized: deterministic swarm control active; local Ollama AI Shadow Mode available and OFF by default.",
                modContainer.getModInfo().getVersion());
    }
}
