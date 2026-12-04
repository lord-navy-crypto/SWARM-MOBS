package dev.swarmmobs.ai;

import dev.swarmmobs.debug.ServerTickSampler;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/**
 * Clears optional, process-static runtime state when a Minecraft server stops.
 *
 * This is important for integrated servers: returning to the title screen and
 * opening another world does not unload the mod classes or reset static fields.
 */
public final class SwarmAiRuntimeLifecycle {
    public static void onServerStopping(ServerStoppingEvent event) {
        resetAiState();
        ServerTickSampler.clear(event.getServer());
    }

    static void resetAiState() {
        SwarmAiActiveState.clear();
        SwarmAiShadowService.reset();
        SwarmAiAutoUpdateService.resetSchedule();
    }

    private SwarmAiRuntimeLifecycle() {}
}
