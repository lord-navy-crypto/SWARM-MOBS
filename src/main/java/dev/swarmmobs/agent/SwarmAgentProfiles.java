package dev.swarmmobs.agent;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Zombie;
import dev.swarmmobs.playerhunter.PlayerHunter;
import dev.swarmmobs.registry.SwarmEntities;

/**
 * Capability mapping for supported heterogeneous swarm members.
 *
 * Supported vanilla swarm members currently include Zombies, Skeletons,
 * Spiders, and Creepers. Species-specific combat handoff remains outside the
 * capability mapping so movement coordination does not replace vanilla combat.
 */
public final class SwarmAgentProfiles {
    private static final SwarmAgentProfile ASSAULT = SwarmAgentProfile.assault();
    private static final SwarmAgentProfile RANGED_SUPPORT = SwarmAgentProfile.rangedSupport();
    private static final SwarmAgentProfile FLANKER = SwarmAgentProfile.flanker();
    private static final SwarmAgentProfile BREACHER = SwarmAgentProfile.breacher();

    public static boolean isSupported(PathfinderMob mob) {
        return mob != null && isSupportedType(mob.getType());
    }

    public static boolean isSupportedType(EntityType<?> type) {
        return type == SwarmEntities.PLAYER_HUNTER.get()
                || type == EntityType.ZOMBIE
                || type == EntityType.SKELETON
                || type == EntityType.SPIDER
                || type == EntityType.CREEPER;
    }

    public static SwarmAgentProfile profile(PathfinderMob mob) {
        if (mob instanceof PlayerHunter hunter) {
            return hunter.prefersRangedSupport() ? RANGED_SUPPORT : ASSAULT;
        }
        if (mob.getType() == EntityType.SKELETON) return RANGED_SUPPORT;
        if (mob.getType() == EntityType.SPIDER) return FLANKER;
        if (mob.getType() == EntityType.CREEPER) return BREACHER;
        return ASSAULT;
    }

    public static SwarmZombieVariant zombieVariant(PathfinderMob mob) {
        return mob instanceof Zombie
                ? SwarmZombieVariantPolicy.forEntity(mob.getUUID())
                : SwarmZombieVariant.GENERALIST;
    }

    public static SwarmRole tacticalRole(
            SwarmAgentArchetype archetype,
            int stableSlot
    ) {
        return SwarmTacticalRolePolicy.roleFor(archetype, stableSlot);
    }

    public static SwarmRole tacticalRole(
            SwarmAgentArchetype archetype,
            int stableSlot,
            SwarmLocalComposition composition
    ) {
        return SwarmTacticalRolePolicy.roleFor(archetype, stableSlot, composition);
    }

    private SwarmAgentProfiles() {}
}
