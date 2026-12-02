package dev.swarmmobs.herd;

import dev.swarmmobs.config.SwarmConfig;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Server-only bounded event index; stores UUID, species and tick, not entities or sources. */
public final class HerdSocialMemory {
    private static final class State {
        final HerdIncidentWindow<EntityType<?>> incidents = new HerdIncidentWindow<>();
        long noEventSkips;
        long scans;
        long budgetDeferred;
        final HerdQueryBudget budget = new HerdQueryBudget(HerdQueryBudget.DEFAULT_MAX_PER_TICK);
    }

    private static final Map<ServerLevel, State> LEVELS = new WeakHashMap<>();
    private static State state(ServerLevel level) {
        return LEVELS.computeIfAbsent(level, unused -> new State());
    }

    public static void onDamage(LivingDamageEvent.Post event) {
        if (!SwarmConfig.ENABLED.get() || !SwarmConfig.HERD_SOCIAL_RECOVERY_ENABLED.get()
                || !(event.getEntity() instanceof Animal animal)
                || !HerdEvents.supportsSocial(animal)
                || !(animal.level() instanceof ServerLevel level)
                || event.getNewDamage() <= 0.0F || !animal.isAlive()) return;
        state(level).incidents.record(animal.getUUID(), animal.getType(), level.getGameTime());
    }

    public static long lastHurt(Animal animal, ServerLevel level) {
        State s = LEVELS.get(level);
        if (s == null || animal.level() != level) return -1L;
        return s.incidents.lastHurt(animal.getUUID(), level.getGameTime());
    }

    public static boolean hasRecoverable(ServerLevel level, EntityType<?> type) {
        State s = LEVELS.get(level);
        return s != null && s.incidents.hasRecoverable(type, level.getGameTime());
    }

    enum QueryPermit { NO_EVENT, GRANTED, DEFERRED }

    static QueryPermit requestQuery(ServerLevel level, EntityType<?> type,
            long now, java.util.UUID requester) {
        State s = LEVELS.get(level);
        if (s == null || !s.incidents.hasRecoverable(type, now)) {
            if (s != null) {
                s.noEventSkips++;
                s.budget.cancel(requester);
            }
            return QueryPermit.NO_EVENT;
        }
        if (!s.budget.tryAcquire(now, requester)) {
            s.budgetDeferred++;
            return QueryPermit.DEFERRED;
        }
        s.scans++;
        return QueryPermit.GRANTED;
    }

    static void cancelQuery(ServerLevel level, java.util.UUID requester) {
        State s = LEVELS.get(level);
        if (s != null) s.budget.cancel(requester);
    }

    public static String report(ServerLevel level) {
        State s = LEVELS.get(level);
        if (s == null) return "Herd recovery: no activity.";
        return "Herd recovery (this dimension): remembered=" +
                s.incidents.size(level.getGameTime()) + ", local scans=" + s.scans
                + ", no-event skips=" + s.noEventSkips
                + ", budget-deferred=" + s.budgetDeferred
                + ", current-tick budget=" + s.budget.used(level.getGameTime())
                + "/" + HerdQueryBudget.DEFAULT_MAX_PER_TICK
                + ", waiting=" + s.budget.waiting(level.getGameTime())
                + ". Cumulative counts, not CPU time.";
    }

    private HerdSocialMemory() {}
}
