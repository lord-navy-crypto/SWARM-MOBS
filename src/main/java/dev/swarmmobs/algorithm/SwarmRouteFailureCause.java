package dev.swarmmobs.algorithm;

/** Independent evidence sources for a route that Minecraft has already tested. */
public enum SwarmRouteFailureCause {
    /** A real createPath result failed the configured reachability/residual test. */
    PATH_EVIDENCE_REJECTED,
    /** The entity's native PathNavigation rejected a real moveTo command. */
    NAVIGATION_COMMAND_REJECTED,
    /** Native navigation accepted a path, but the mob made insufficient physical progress. */
    NAVIGATION_STALLED
}
