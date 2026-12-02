package dev.swarmmobs.herd;

import dev.swarmmobs.config.SwarmConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.goal.PanicGoal;

/** Vanilla panic navigation triggered by a locally witnessed herd signal. */
public final class HerdPanicGoal extends PanicGoal {
    private final Animal animal;

    public HerdPanicGoal(Animal animal) {
        super(animal, 1.15);
        this.animal = animal;
    }

    @Override
    protected boolean shouldPanic() {
        if (!SwarmConfig.ENABLED.get() || !SwarmConfig.HERD_ALERT_ENABLED.get()
                || !(animal.level() instanceof ServerLevel level)
                || !animal.isAlive() || animal.isNoAi() || animal.isInLove()) return false;
        return HerdAlertMemory.isAlerted(animal, level);
    }

    @Override
    public boolean canContinueToUse() {
        return SwarmConfig.ENABLED.get() && SwarmConfig.HERD_ALERT_ENABLED.get()
                && super.canContinueToUse();
    }
}
