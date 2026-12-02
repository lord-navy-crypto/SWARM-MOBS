package dev.swarmmobs.herd;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Logical-server-only installation; no modifications to target selectors. */
public final class HerdEvents {
    private static final Set<Animal> INSTALLED =
            Collections.newSetFromMap(new WeakHashMap<>());

    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()
                || !(event.getEntity() instanceof Animal animal)
                || !(animal instanceof Pig || animal instanceof Cow || animal instanceof Sheep))
            return;
        if (INSTALLED.add(animal)) animal.goalSelector.addGoal(2, new HerdPanicGoal(animal));
    }

    private HerdEvents() {}
}
