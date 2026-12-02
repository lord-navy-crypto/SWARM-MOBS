package dev.swarmmobs.herd;

import dev.swarmmobs.config.SwarmConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.goal.PanicGoal;

/** Only extends vanilla livestock panic with a directly observed peer event. */
public final class HerdPanicGoal extends PanicGoal {
    private final Animal animal;
    private long nextSample;

    public HerdPanicGoal(Animal animal) {
        super(animal, 1.15);
        this.animal = animal;
    }

    @Override
    protected boolean shouldPanic() {
        if (!SwarmConfig.ENABLED.get() || !SwarmConfig.HERD_ALERT_ENABLED.get()
                || !(animal.level() instanceof ServerLevel level)
                || !animal.isAlive() || animal.isNoAi() || animal.isInLove()
                || level.players().isEmpty()) return false;
        long now = level.getGameTime();
        if (!HerdAlertPolicy.due(now, nextSample)) return false;
        nextSample = HerdAlertPolicy.nextSample(now);
        for (Animal peer : level.getEntitiesOfClass(Animal.class,
                animal.getBoundingBox().inflate(6.0),
                candidate -> candidate != animal && candidate.isAlive()
                        && candidate.getType() == animal.getType()
                        && (candidate.hurtTime > 0 || candidate.isOnFire()))) {
            if (HerdAlertPolicy.observable(true, true, animal.hasLineOfSight(peer), true))
                return true;
        }
        return false;
    }

    @Override
    public boolean canContinueToUse() {
        return SwarmConfig.ENABLED.get() && SwarmConfig.HERD_ALERT_ENABLED.get()
                && super.canContinueToUse();
    }
}
