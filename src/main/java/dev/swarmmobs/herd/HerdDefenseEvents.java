package dev.swarmmobs.herd;

import dev.swarmmobs.config.SwarmConfig;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Server-side, bounded vanilla game response. No new navigation or targets. */
public final class HerdDefenseEvents {
    private static final Map<Animal, Long> NEXT = new WeakHashMap<>();
    private static final float RESPONSE_DAMAGE = 1.0F;

    public static void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Animal animal)
                || !(animal instanceof Pig || animal instanceof Cow || animal instanceof Sheep)
                || !(animal.level() instanceof ServerLevel level)
                || !SwarmConfig.ENABLED.get() || !SwarmConfig.HERD_DEFENSE_ENABLED.get()
                || animal.isNoAi() || event.getNewDamage() <= 0.0F) return;
        if (!(event.getSource().getEntity() instanceof LivingEntity other)
                || event.getSource().getDirectEntity() != other
                || other == animal || other instanceof Animal || !other.isAlive()
                || other.level() != level
                || (other instanceof Player p && (p.isCreative() || p.isSpectator()))) return;
        long now = level.getGameTime();
        if (!HerdDefensePolicy.eligible(!animal.isBaby(), animal.isAlive(),
                true, true, animal.distanceToSqr(other), now,
                NEXT.getOrDefault(animal, 0L))) return;
        NEXT.put(animal, HerdDefensePolicy.nextAllowed(now));
        other.hurt(animal.damageSources().mobAttack(animal), RESPONSE_DAMAGE);
    }

    private HerdDefenseEvents() {}
}
