# Three-dimensional navigation — vertical fallback

The local obstacle planner remains horizontal-first. When the front probe is blocked, it evaluates the existing lateral candidates and validates them with the shared path-evidence budget.

If none of those candidates yields a valid route, the planner may test up to two bounded vertical waypoints in the observed target's elevation direction (or upward for a nearly level target). A candidate is considered only when:

- all body and support blocks are inside world bounds and already loaded;
- collision and walkability probes pass;
- the route-failure memory does not mark the location as recently failed;
- the shared path-evidence budget grants one query; and
- Minecraft PathNavigation reports a complete, acceptable path.

A successful vertical waypoint carries an explicit Y coordinate through the detour lease and movement command. Detour arrival is measured in 3D, not only X/Z. Horizontal candidates remain preferred whenever one is valid. Spiders continue to use their existing native wall-climbing path.

This does not force chunk loads, bypass collision, or issue a direct teleport. The deterministic Minecraft navigator validates and executes the route. If vertical evidence is unavailable or rejected, the existing deterministic route and recovery behavior remain in control.
