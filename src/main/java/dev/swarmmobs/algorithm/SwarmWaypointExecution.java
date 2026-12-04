package dev.swarmmobs.algorithm;

/**
 * Actual Minecraft NPC waypoint execution, not planned coordinates.
 * A native navigation acceptance starts an episode; only subsequent
 * physical position samples can complete it. No world or path queries.
 * Runtime-only counters survive target changes; pending waypoints do not.
 */
public final class SwarmWaypointExecution {
    private static final double SAME_WAYPOINT = 0.35;
    private static final double ARRIVAL_XZ = 1.0;
    private static final double ARRIVAL_Y = 1.0;
    private double x, y, z;
    private boolean pending;
    private boolean completed;
    private boolean hasWaypoint;
    private long accepted;
    private long arrivals;

    public void accept(double x, double y, double z) {
        if (!finite(x, y, z)) return;
        accepted++;
        // Periodic refresh of the same command is not a new arrival episode.
        if (hasWaypoint && Math.hypot(x - this.x, z - this.z) <= SAME_WAYPOINT
                && Math.abs(y - this.y) <= SAME_WAYPOINT) return;
        this.x = x;
        this.y = y;
        this.z = z;
        hasWaypoint = true;
        pending = true;
        completed = false;
    }

    public boolean observe(double x, double y, double z) {
        if (!pending || completed || !finite(x, y, z)) return false;
        if (Math.hypot(x - this.x, z - this.z) > ARRIVAL_XZ
                || Math.abs(y - this.y) > ARRIVAL_Y) return false;
        pending = false;
        completed = true;
        arrivals++;
        return true;
    }

    public void cancel() {
        pending = false;
        completed = false;
        hasWaypoint = false;
    }

    public long acceptedCommands() { return accepted; }
    public long arrivedWaypoints() { return arrivals; }
    public boolean pending() { return pending; }
    public double waypointX() { return x; }
    public double waypointY() { return y; }
    public double waypointZ() { return z; }

    private static boolean finite(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }
}
