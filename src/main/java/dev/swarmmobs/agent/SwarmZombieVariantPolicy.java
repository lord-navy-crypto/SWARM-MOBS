package dev.swarmmobs.agent;

import java.util.UUID;

/** Stable, allocation-free variant assignment based on the persistent entity UUID. */
public final class SwarmZombieVariantPolicy {
    public static SwarmZombieVariant forEntity(UUID entityId) {
        if (entityId == null) return SwarmZombieVariant.GENERALIST;
        long seed = entityId.getMostSignificantBits()
                ^ Long.rotateLeft(entityId.getLeastSignificantBits(), 23);
        int bucket = (int) Math.floorMod(mix64(seed), 100L);

        if (bucket < 40) return SwarmZombieVariant.GENERALIST;
        if (bucket < 60) return SwarmZombieVariant.SCOUT;
        if (bucket < 75) return SwarmZombieVariant.PATHFINDER;
        if (bucket < 90) return SwarmZombieVariant.RELAY;
        return SwarmZombieVariant.RECOVERY;
    }

    private static long mix64(long value) {
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }

    private SwarmZombieVariantPolicy() {}
}
