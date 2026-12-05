package dev.swarmmobs.registry;
import dev.swarmmobs.playerhunter.PlayerHunter;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
public final class SwarmPlayerHunterRegistration {
    public static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(SwarmEntities.PLAYER_HUNTER.get(), PlayerHunter.createAttributes().build());
    }
    public static void registerSpawnPlacements(RegisterSpawnPlacementsEvent event) {
        event.register(SwarmEntities.PLAYER_HUNTER.get(), SpawnPlacementTypes.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules,
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }
    private SwarmPlayerHunterRegistration() {}
}
