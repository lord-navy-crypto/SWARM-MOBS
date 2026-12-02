package dev.swarmmobs.herd;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.Wolf;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Logical-server-only installation; no modifications to target selectors. */
public final class HerdEvents {
    private static final Set<Animal> INSTALLED =
            Collections.newSetFromMap(new WeakHashMap<>());

    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()
                || !(event.getEntity() instanceof Animal animal)
                || !supportsSocial(animal)) return;
        if (!INSTALLED.add(animal)) return;
        if (animal instanceof Pig || animal instanceof Cow || animal instanceof Sheep)
            animal.goalSelector.addGoal(2, new HerdPanicGoal(animal));
        animal.goalSelector.addGoal(7, new HerdSocialRecoveryGoal(animal));
    }

    static boolean supportsSocial(Animal animal) {
        return animal instanceof Pig || animal instanceof Cow
                || animal instanceof Sheep || animal instanceof Wolf;
    }

    static boolean availableForSocial(Animal animal) {
        return animal.isAlive() && !animal.isNoAi() && !animal.isOnFire()
                && animal.hurtTime == 0 && !animal.isInLove()
                && !animal.isPassenger() && animal.getTarget() == null
                && (!(animal instanceof Wolf wolf) || !wolf.isTame());
    }

    private HerdEvents() {}
}
