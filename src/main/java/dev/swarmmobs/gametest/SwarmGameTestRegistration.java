package dev.swarmmobs.gametest;

import net.neoforged.neoforge.event.RegisterGameTestsEvent;

public final class SwarmGameTestRegistration {
    public static void register(RegisterGameTestsEvent event) {
        event.register(HerdRuntimeGameTests.class);
        if (Boolean.getBoolean("swarmmobs.gametest.focused")) {
            event.register(SwarmCooperationGameTests.class);
            event.register(SwarmMovementScaleGameTests.class);
            event.register(SwarmAiDimensionGameTests.class);
            event.register(PlayerHunterGameTests.class);
            return;
        }
        event.register(SwarmRuntimeGameTests.class);
        event.register(ConnectedColonyGameTests.class);
        event.register(PlayerHunterGameTests.class);
    }

    private SwarmGameTestRegistration() {}
}
