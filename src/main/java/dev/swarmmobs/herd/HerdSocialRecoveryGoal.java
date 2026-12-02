package dev.swarmmobs.herd;

import dev.swarmmobs.config.SwarmConfig;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;

/** Low-priority vanilla navigation for brief calm social visits. */
public final class HerdSocialRecoveryGoal extends Goal {
    private final Animal animal;
    private Animal peer;
    private long nextSample = -1L;
    private long endTick;
    private boolean moving;
    private static final Map<ServerLevel, HerdVisitBoard> BOARDS = new WeakHashMap<>();
    private static final int MAX_RECENT_VISITS = 8;
    private final Map<UUID, Long> recentVisits = new LinkedHashMap<>();
    private HerdVisitBoard activeBoard;
    private UUID reservedPeer;

    private static HerdVisitBoard board(ServerLevel level) {
        return BOARDS.computeIfAbsent(level, unused -> new HerdVisitBoard());
    }

    public HerdSocialRecoveryGoal(Animal animal) {
        this.animal = animal;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private boolean enabled() {
        return SwarmConfig.ENABLED.get() && SwarmConfig.HERD_SOCIAL_RECOVERY_ENABLED.get();
    }

    @Override
    public boolean canUse() {
        if (!(animal.level() instanceof ServerLevel level)) return false;
        if (!enabled() || !HerdEvents.availableForSocial(animal) || level.players().isEmpty()) {
            HerdSocialMemory.cancelQuery(level, animal.getUUID());
            return false;
        }
        long now = level.getGameTime();
        if (nextSample < 0L) nextSample = HerdSocialRecoveryPolicy.later(now,
                Math.floorMod(animal.getId(), (int) HerdSocialRecoveryPolicy.SAMPLE_TICKS));
        if (now < nextSample) return false;
        nextSample = HerdSocialRecoveryPolicy.later(now, HerdSocialRecoveryPolicy.SAMPLE_TICKS);
        peer = null;
        recentVisits.values().removeIf(tick -> now < tick
                || now - tick >= HerdSocialRecoveryPolicy.MEMORY_TICKS);
        HerdSocialMemory.QueryPermit permit =
                HerdSocialMemory.requestQuery(level, animal.getType(), now, animal.getUUID());
        if (permit == HerdSocialMemory.QueryPermit.NO_EVENT) return false;
        if (permit == HerdSocialMemory.QueryPermit.DEFERRED) {
            // Retry next tick so a deterministic sampling cohort cannot starve.
            nextSample = HerdSocialRecoveryPolicy.later(now, 1L);
            return false;
        }
        HerdVisitBoard visits = board(level);
        double best = Double.POSITIVE_INFINITY;
        for (Animal candidate : level.getEntitiesOfClass(Animal.class,
                animal.getBoundingBox().inflate(8.0),
                other -> other != animal && other.getType() == animal.getType()
                        && HerdEvents.availableForSocial(other))) {
            long hurt = HerdSocialMemory.lastHurt(candidate, level);
            if (!HerdSocialRecoveryPolicy.recentAndQuiet(now, hurt)
                    || recentVisits.getOrDefault(candidate.getUUID(), -1L) == hurt
                    || !visits.available(animal.getUUID(), candidate.getUUID(), now))
                continue;
            double distance = animal.distanceToSqr(candidate);
            if (!HerdSocialRecoveryPolicy.visitDistance(distance) || distance >= best
                    || !animal.hasLineOfSight(candidate)) continue;
            peer = candidate;
            best = distance;
        }
        return peer != null;
    }

    @Override
    public void start() {
        if (peer == null || !(animal.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        HerdVisitBoard visits = board(level);
        long hurt = HerdSocialMemory.lastHurt(peer, level);
        if (!HerdEvents.availableForSocial(peer)
                || !HerdSocialRecoveryPolicy.recentAndQuiet(now, hurt)
                || !visits.claim(animal.getUUID(), peer.getUUID(), now)) return;
        activeBoard = visits;
        reservedPeer = peer.getUUID();
        endTick = HerdSocialRecoveryPolicy.later(now, HerdSocialRecoveryPolicy.VISIT_TICKS);
        // Even a failed path should not be retried for the same incident.
        recentVisits.put(reservedPeer, hurt);
        if (recentVisits.size() > MAX_RECENT_VISITS)
            recentVisits.remove(recentVisits.keySet().iterator().next());
        moving = animal.getNavigation().moveTo(peer, 0.85);
        if (!moving) releaseVisit();
    }

    @Override
    public boolean canContinueToUse() {
        if (!enabled() || !moving || peer == null || !(animal.level() instanceof ServerLevel level)
                || peer.level() != level || level.getGameTime() >= endTick
                || !HerdEvents.availableForSocial(animal) || !HerdEvents.availableForSocial(peer)
                || !HerdSocialRecoveryPolicy.recentAndQuiet(level.getGameTime(),
                        HerdSocialMemory.lastHurt(peer, level))) return false;
        return HerdSocialRecoveryPolicy.visitDistance(animal.distanceToSqr(peer))
                && !animal.getNavigation().isDone();
    }

    @Override
    public void stop() {
        if (moving) animal.getNavigation().stop();
        moving = false;
        releaseVisit();
        peer = null;
    }

    private void releaseVisit() {
        if (activeBoard != null && reservedPeer != null)
            activeBoard.release(animal.getUUID(), reservedPeer);
        activeBoard = null;
        reservedPeer = null;
    }
}
