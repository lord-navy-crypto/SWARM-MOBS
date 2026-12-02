package dev.swarmmobs.herd;

import dev.swarmmobs.config.SwarmConfig;
import java.util.EnumSet;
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
    private long lastVisitedIncident = -1L;
    private java.util.UUID lastVisitedPeer;

    public HerdSocialRecoveryGoal(Animal animal) {
        this.animal = animal;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private boolean enabled() {
        return SwarmConfig.ENABLED.get() && SwarmConfig.HERD_SOCIAL_RECOVERY_ENABLED.get();
    }

    @Override
    public boolean canUse() {
        if (!enabled() || !(animal.level() instanceof ServerLevel level)
                || !HerdEvents.availableForSocial(animal) || level.players().isEmpty()) return false;
        long now = level.getGameTime();
        if (nextSample < 0L) nextSample = HerdSocialRecoveryPolicy.later(now,
                Math.floorMod(animal.getId(), (int) HerdSocialRecoveryPolicy.SAMPLE_TICKS));
        if (now < nextSample) return false;
        nextSample = HerdSocialRecoveryPolicy.later(now, HerdSocialRecoveryPolicy.SAMPLE_TICKS);
        peer = null;
        double best = Double.POSITIVE_INFINITY;
        for (Animal candidate : level.getEntitiesOfClass(Animal.class,
                animal.getBoundingBox().inflate(8.0),
                other -> other != animal && other.getType() == animal.getType()
                        && HerdEvents.availableForSocial(other))) {
            long hurt = HerdSocialMemory.lastHurt(candidate, level);
            if (!HerdSocialRecoveryPolicy.recentAndQuiet(now, hurt)
                    || (candidate.getUUID().equals(lastVisitedPeer) && hurt == lastVisitedIncident))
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
        endTick = HerdSocialRecoveryPolicy.later(level.getGameTime(), HerdSocialRecoveryPolicy.VISIT_TICKS);
        lastVisitedPeer = peer.getUUID();
        lastVisitedIncident = HerdSocialMemory.lastHurt(peer, level);
        moving = animal.getNavigation().moveTo(peer, 0.85);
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
        peer = null;
    }
}
