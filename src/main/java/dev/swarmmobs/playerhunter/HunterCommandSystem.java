package dev.swarmmobs.playerhunter;

import dev.swarmmobs.agent.SwarmAgentProfiles;
import dev.swarmmobs.agent.SwarmSocialDelivery;
import dev.swarmmobs.algorithm.SwarmCommunicationPolicy;
import dev.swarmmobs.config.SwarmConfig;
import dev.swarmmobs.data.SwarmAttachments;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;

import java.util.Comparator;

/** Bridges the elite Minecraft entity to the existing shared encounter planner.
 * Reports observations, never overrides another mob's navigation or attack target.
 */
public final class HunterCommandSystem {
    private static final int MAX_REPORTS = 12;

    public static boolean eligible(boolean enabled, boolean leader, boolean direct,
            boolean validTarget, long age, long memory) {
        return enabled && leader && direct && validTarget && age >= 0 && age <= memory;
    }

    public static int publishEncounter(PlayerHunter hunter, Player target, double radius, long deliveryRound) {
        if (hunter.level().isClientSide || hunter.isNoAi() || !hunter.isAlive()
                || !SwarmConfig.ENABLED.get() || !SwarmConfig.COMMUNICATION_ENABLED.get()) return 0;
        var state = hunter.getData(SwarmAttachments.AGENT_STATE.get());
        var observation = state.targetObservation();
        long now = hunter.level().getGameTime();
        if (observation == null || !observation.hasFinitePosition()
                || !observation.targetId().equals(target.getUUID())
                || !eligible(true, hunter.isGroupLeader(), state.directObservation() && hunter.hasLineOfSight(target),
                        target.isAlive() && !target.isCreative() && !target.isSpectator(),
                        now - observation.observationTick(), SwarmConfig.TARGET_MEMORY_TICKS.get())) return 0;

        double range = Math.min(radius, SwarmConfig.COMMUNICATION_RADIUS.get());
        if (!Double.isFinite(range) || range <= 0) return 0;
        var peers = hunter.level().getEntitiesOfClass(PathfinderMob.class,
                hunter.getBoundingBox().inflate(range, 8.0, range),
                peer -> peer != hunter && peer.isAlive() && !peer.isNoAi()
                        && SwarmAgentProfiles.isSupported(peer)
                        && hunter.distanceToSqr(peer) <= range * range
                        && (peer.getTarget() == null || !peer.getTarget().isAlive()
                            || peer.getTarget() == target));
        peers.sort(Comparator.comparingDouble((PathfinderMob peer) -> hunter.distanceToSqr(peer))
                .thenComparing(PathfinderMob::getUUID));
        int accepted = 0;
        for (PathfinderMob peer : SwarmSocialDelivery.balanced(peers, PathfinderMob::getType, MAX_REPORTS, deliveryRound)) {
            var message = SwarmCommunicationPolicy.maybeTransmit(hunter.getUUID(), peer.getUUID(),
                    observation, now, SwarmConfig.COMMUNICATION_LATENCY_TICKS.get(),
                    SwarmConfig.COMMUNICATION_PACKET_DROP_RATE.get(),
                    SwarmConfig.COMMUNICATION_EXPERIMENT_SEED.get());
            if (message.isPresent() && peer.getData(SwarmAttachments.AGENT_STATE.get())
                    .enqueueTargetMessage(message.get())) accepted++;
        }
        return accepted;
    }
    private HunterCommandSystem() {}
}
