package dev.swarmmobs.debug;

import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/** Optional server-wide wall time sampling, confined to the server thread. */
public final class ServerTickSampler {
    private static final int CAPACITY = 1200;
    private static final Map<MinecraftServer, Session> SESSIONS = new WeakHashMap<>();

    private static final class Session {
        final TickDurationWindow window = new TickDurationWindow(CAPACITY);
        boolean active = true;
        boolean pending;
        long startNanos;
    }

    public static void start(MinecraftServer server) {
        SESSIONS.put(server, new Session());
    }

    public static void stop(MinecraftServer server) {
        Session s = SESSIONS.get(server);
        if (s != null) {
            s.active = false;
            s.pending = false;
        }
    }

    public static void clear(MinecraftServer server) {
        SESSIONS.remove(server);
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
        if (elapsed >= 0) s.window.add(elapsed);
    }

    public static String report(MinecraftServer server) {
        Session s = SESSIONS.get(server);
        if (s == null) return "Server tick sampler OFF; no samples.";
        var v = s.window.snapshot();
        if (v.count() == 0) return "Server tick sampler " +
                (s.active ? "ON" : "OFF") + "; no completed samples.";
        return String.format(Locale.ROOT,
                "Server tick sampler %s: n=%d/%d, mean=%.3f ms, p95=%.3f ms, max=%.3f ms, >50 ms=%d (%.1f%%). Server-wide event interval, not mod CPU.",
                s.active ? "ON" : "OFF", v.count(), CAPACITY, v.meanMs(),
                v.p95Ms(), v.maxMs(), v.over50ms(), 100.0 * v.over50ms() / v.count());
    }

    private ServerTickSampler() {}
}
