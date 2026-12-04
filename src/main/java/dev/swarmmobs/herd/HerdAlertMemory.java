package dev.swarmmobs.herd;

import dev.swarmmobs.config.SwarmConfig;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Event-driven local herd alarm. One witnessed incident fans out a short-lived
 * signal to visible same-species peers; their PanicGoal uses a constant-time lookup.
 */
public final class HerdAlertMemory {
    private static final long SIGNAL_TICKS = 40L;
    private static final long SOURCE_COOLDOWN_TICKS = 20L;
    private static final Map<ServerLevel, HerdAlertSignals> LEVELS = new WeakHashMap<>();
    private static final Map<Animal, Long> NEXT_PUBLISH = new WeakHashMap<>();

    private static boolean enabled() {
        return SwarmConfig.ENABLED.get() && SwarmConfig.HERD_ALERT_ENABLED.get();
    }

    private static boolean supports(Animal animal) {
        return animal instanceof Pig || animal instanceof Cow || animal instanceof Sheep;
    }

    public static void onDamage(LivingDamageEvent.Post event) {
        if (!enabled() || !(event.getEntity() instanceof Animal source)
                || !supports(source) || !(source.level() instanceof ServerLevel level)
                || !source.isAlive() || event.getNewDamage() <= 0.0F) return;
        publish(source, level);
    }

    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!enabled() || !(event.getEntity() instanceof Animal source)
                || !supports(source) || !source.isOnFire()
                || !(source.level() instanceof ServerLevel level)) return;
        publish(source, level);
    }

    private static void publish(Animal source, ServerLevel level) {
        long now = level.getGameTime();
        if (now < NEXT_PUBLISH.getOrDefault(source, Long.MIN_VALUE)) return;
        NEXT_PUBLISH.put(source, HerdSocialRecoveryPolicy.later(now, SOURCE_COOLDOWN_TICKS));
        HerdAlertSignals signals = LEVELS.computeIfAbsent(level, unused -> new HerdAlertSignals());
        signals.publish(source.getUUID(), now, SIGNAL_TICKS);
        for (Animal peer : level.getEntitiesOfClass(Animal.class,
                source.getBoundingBox().inflate(6.0),
                candidate -> candidate != source && candidate.isAlive()
                        && candidate.getType() == source.getType())) {
            if (source.hasLineOfSight(peer))
                signals.publish(peer.getUUID(), now, SIGNAL_TICKS);
        }
    }

    public static boolean isAlerted(Animal animal, ServerLevel level) {
        HerdAlertSignals signals = LEVELS.get(level);
        return signals != null && animal.level() == level
                && signals.isActive(animal.getUUID(), level.getGameTime());
    }

    public static String report(ServerLevel level) {
        HerdAlertSignals signals = LEVELS.get(level);
        return "Herd alerts: active signal records="
                + (signals == null ? 0 : signals.size(level.getGameTime())) + ".";
    }

    private HerdAlertMemory() {}
}
