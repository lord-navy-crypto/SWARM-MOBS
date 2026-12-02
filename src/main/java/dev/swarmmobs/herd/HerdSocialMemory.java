package dev.swarmmobs.herd;

import dev.swarmmobs.config.SwarmConfig;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Server-only transient event memory. Never stores the damage source. */
public final class HerdSocialMemory {
    private record Incident(long tick, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension) {}
    private static final Map<Animal, Incident> INCIDENTS = new WeakHashMap<>();

    public static void onDamage(LivingDamageEvent.Post event) {
        if (!SwarmConfig.ENABLED.get() || !SwarmConfig.HERD_SOCIAL_RECOVERY_ENABLED.get()
                || !(event.getEntity() instanceof Animal animal)
                || !HerdEvents.supportsSocial(animal)
                || !(animal.level() instanceof ServerLevel level)
                || event.getNewDamage() <= 0.0F || !animal.isAlive()) return;
        INCIDENTS.put(animal, new Incident(level.getGameTime(), level.dimension()));
    }

    static long lastHurt(Animal animal, ServerLevel level) {
        Incident incident = INCIDENTS.get(animal);
        if (incident == null || !incident.dimension().equals(level.dimension())) return -1L;
        long now = level.getGameTime();
        if (now < incident.tick() || now - incident.tick() >= HerdSocialRecoveryPolicy.MEMORY_TICKS) {
            INCIDENTS.remove(animal);
            return -1L;
        }
        return incident.tick();
    }

    private HerdSocialMemory() {}
}
