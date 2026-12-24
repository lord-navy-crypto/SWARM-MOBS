package dev.swarmmobs.debug;

import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Optional server-wide and Swarm event-handler wall-time sampling.
 * All session/window mutations are confined to the owning logical server thread.
 */
public final class ServerTickSampler {
    private static final int CAPACITY = 1200;
    private static final int P95_REFRESH_TICKS = 20;
    private static final long NOT_SAMPLED = Long.MIN_VALUE;
    private static final Map<MinecraftServer, Session> SESSIONS = new WeakHashMap<>();
    private static final AtomicInteger ACTIVE_SESSIONS = new AtomicInteger();

    private static final class Session {
        final TickDurationWindow window = new TickDurationWindow(CAPACITY);
        final TickDurationWindow swarmHandlerWindow = new TickDurationWindow(CAPACITY);
        boolean active = true;
        boolean pending;
        long startNanos;
        long swarmHandlerCalls;
        int ticksSinceRefresh;
        double cachedServerP95;
        double cachedHandlerP95;
    }

    public static void start(MinecraftServer server) {
        Session previous = SESSIONS.put(server, new Session());
        if (previous == null || !previous.active) {
            ACTIVE_SESSIONS.incrementAndGet();
        }
    }

    public static void stop(MinecraftServer server) {
        Session s = SESSIONS.get(server);
        if (s != null && s.active) {
            s.active = false;
            s.pending = false;
            ACTIVE_SESSIONS.decrementAndGet();
        }
    }

    public static void clear(MinecraftServer server) {
        Session s = SESSIONS.remove(server);
        if (s != null && s.active) {
            ACTIVE_SESSIONS.decrementAndGet();
        }
    }

    /**
     * Starts an optional sample for one supported mob's SwarmMobEvents handler.
     * The sentinel avoids nanoTime calls and map lookups when sampling is off.
     */
    public static long beginSwarmEntityTick(MinecraftServer server) {
        if (ACTIVE_SESSIONS.get() <= 0) {
            return NOT_SAMPLED;
        }
        Session s = SESSIONS.get(server);
        if (s == null || !s.active) {
            return NOT_SAMPLED;
        }
        return System.nanoTime();
    }

    public static void endSwarmEntityTick(MinecraftServer server, long startNanos) {
        if (startNanos == NOT_SAMPLED) {
            return;
        }
        Session s = SESSIONS.get(server);
        if (s == null || !s.active) {
            return;
        }
        long elapsed = System.nanoTime() - startNanos;
        if (elapsed >= 0) {
            s.swarmHandlerWindow.add(elapsed);
            s.swarmHandlerCalls++;
        }
    }

    public static void onPre(ServerTickEvent.Pre event) {
        Session s = SESSIONS.get(event.getServer());
        if (s == null || !s.active) return;
        s.startNanos = System.nanoTime();
        s.pending = true;
    }

    public static void onPost(ServerTickEvent.Post event) {
        Session s = SESSIONS.get(event.getServer());
        if (s == null || !s.active || !s.pending) return;
        long elapsed = System.nanoTime() - s.startNanos;
        s.pending = false;
        if (elapsed >= 0) {
            s.window.add(elapsed);
            // Once a second per server, not once per Hunter. Reports remain on-demand.
            if (++s.ticksSinceRefresh >= P95_REFRESH_TICKS) {
                s.cachedServerP95 = s.window.snapshot().p95Ms();
                s.cachedHandlerP95 = s.swarmHandlerWindow.snapshot().p95Ms();
                s.ticksSinceRefresh = 0;
            }
        }
    }

    /** Server-wide P95 in milliseconds, or zero when sampling is inactive. */
    public static double serverP95Ms(MinecraftServer server) {
        Session session = SESSIONS.get(server);
        return session == null || !session.active
                ? 0.0 : session.cachedServerP95;
    }

    /** Swarm entity-handler P95 in milliseconds, or zero when unsampled. */
    public static double swarmHandlerP95Ms(MinecraftServer server) {
        Session session = SESSIONS.get(server);
        return session == null || !session.active
                ? 0.0 : session.cachedHandlerP95;
    }

    public static String report(MinecraftServer server) {
        Session s = SESSIONS.get(server);
        if (s == null) {
            return "Server tick sampler OFF; no samples. "
                    + "SwarmMobEvents handler sampler OFF.";
        }

        var serverTicks = s.window.snapshot();
        String serverReport = serverTicks.count() == 0
                ? "Server tick sampler " + (s.active ? "ON" : "OFF")
                    + "; no completed server-tick samples."
                : String.format(Locale.ROOT,
                    "Server tick sampler %s: n=%d/%d, mean=%.3f ms, p95=%.3f ms, "
                            + "max=%.3f ms, >50 ms=%d (%.1f%%). Server-wide event interval, not mod CPU.",
                    s.active ? "ON" : "OFF", serverTicks.count(), CAPACITY,
                    serverTicks.meanMs(), serverTicks.p95Ms(), serverTicks.maxMs(),
                    serverTicks.over50ms(), 100.0 * serverTicks.over50ms() / serverTicks.count());

        var swarmHandler = s.swarmHandlerWindow.snapshot();
        String handlerReport = swarmHandler.count() == 0
                ? "SwarmMobEvents handler: no completed supported-entity samples."
                : String.format(Locale.ROOT,
                    "SwarmMobEvents handler: calls=%d, recent=%d/%d, mean=%.3f ms, "
                            + "p95=%.3f ms, max=%.3f ms. Measures this mod listener only; "
                            + "excludes vanilla goals and other event handlers.",
                    s.swarmHandlerCalls, swarmHandler.count(), CAPACITY,
                    swarmHandler.meanMs(), swarmHandler.p95Ms(), swarmHandler.maxMs());

        return serverReport + " " + handlerReport;
    }

    private ServerTickSampler() {}
}
