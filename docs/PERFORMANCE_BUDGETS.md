# SWARM-MOBS Performance Budgets

## Runtime rules

- All Minecraft world, entity, navigation, and attachment reads/writes remain on the logical server thread. Do not move `Level`, `Entity`, `PathNavigation`, or mutable attachment access to worker threads.
- Parallelize independent development and CI work (source review, pure-policy tests, documentation checks). Runtime parallel computation is only appropriate for immutable snapshots; results must be validated and applied back on the server thread.
- Planning is already staggered per mob by `PLAN_INTERVAL_TICKS`; preserve that behavior.
- Local peer selection is capped by `MAX_NEIGHBORS`. Selection must not copy and fully sort a dense candidate list.
- Path-evidence requests remain bounded by `NAV_PATH_EVIDENCE_BUDGET_PER_TICK`.
- Obstacle terrain probes run at most once per configured interval while a destination is stable. A destination shift of at least one block triggers an immediate probe. A deferred probe does not advance the cadence clock.
- Species capability and locomotion profiles are immutable shared values; do not allocate a new profile on every neighbor lookup.
- Terrain support checks short-circuit on the first valid support block and do not allocate per-probe scratch arrays.

## Current defaults and guardrails

| Control | Default | Guardrail |
|---|---:|---|
| Planner interval | 6 ticks | Per-mob staggered schedule |
| Maximum neighbors | 12 | Configured cap |
| Path-evidence budget | 96 queries/tick | Shared per-level quota |
| Obstacle probe interval | 6 ticks | Immediate on >=1 block destination shift |
| Obstacle lateral candidates | 4 | Fixed-size candidate set |

## Validation

1. Run JUnit tests for bounded top-k selection, stable tie ordering, and obstacle-probe cadence.
2. Run NeoForge Runtime GameTests to validate that cadence changes do not break navigation acceptance, obstacle detours, or Spider native climbing.
3. Compare equivalent scenes before/after with the same world seed, entity count, view distance, and server settings.
4. Use Minecraft's debug profiler (F3+L) with supported mobs present. Inspect server-side entity tick and custom profiler sections.
5. Use a short Java Flight Recorder capture for CPU samples, thread load, allocation pressure, and GC pauses. Do not infer performance from compile time alone.

No CPU/TPS percentage improvement is claimed until an equivalent in-game profile has been captured and compared.


## Coordinated lane selection cost

- Build the same-target peer-position snapshot once per staggered planner sample and reuse it for adaptive formation, Creeper staging, and lane-diversity scoring.
- Dense-group lane selection is limited to direct, high-confidence combat samples with at least three nearby same-target peers.
- Candidate occupancy uses squared-distance comparisons; it does not allocate intermediate vectors or perform a square root per peer.
- At most two already-loaded block locations are checked for the side-lane proposal. This does not add a Minecraft PathNavigation query or change the shared 96-query/tick evidence budget.
- Keep Ranged Support and Creeper Breacher out of this optional diversion path; their existing firing/staging constraints remain authoritative.


## Cross-species traffic snapshot

- The route-spacing candidate scorer reuses the current same-target neighbor snapshot across Zombie, Spider, Skeleton, and Creeper movement.
- Occupancy scoring remains a bounded pass over nearby peers and two side candidates; it adds no new entity enumeration or pathfinder query.
- Role preferences are deterministic and use the existing stable formation slot and previous-side memory; no per-tick randomization or centralized coordinator is added.
- The final crowd waypoint uses the same self-to-destination approach axis as its loaded-block feasibility probes; do not validate one axis and apply another.
- Four-species occupancy uses squared X/Z deltas directly, avoiding a temporary vector and square root for each peer comparison.
- Capability-slot and vacant-flank ranks now count unique preceding UUIDs in the capped local roster instead of building and sorting temporary roster lists for every mob. Results remain deterministic and independent of neighbor iteration order.

## CI regression diagnostics

The focused JUnit job explicitly includes bounded neighbor selection, navigation
command policy, obstacle probe cadence, path query budgets, and sensing telemetry.
Both successful and failed runs preserve JUnit XML/HTML reports and the GameTest
console log as separate diagnostic artifacts. The runtime pipeline uses pipefail
so logging cannot hide a nonzero Gradle or timeout exit status. These artifacts
support failure investigation but do not establish a measured MSPT improvement.

## Path-evidence waiter safety

The per-level path-evidence FIFO is bounded to 4,096 UUID waiters. A zero-cost
planning episode removes any stale queued demand; an episode that exceeds the
current token cap is not allowed to retain an impossible head reservation.
When the configured cap shrinks, queued requests that can no longer fit are
pruned immediately. Active waiters retain insertion order when their request
tick is refreshed. These safeguards prevent stale or impossible path queries
from protecting tokens indefinitely and bound queue memory independently of
the number of loaded mobs. JUnit covers zero-cost cancellation, cap shrink,
FIFO service, expiry, cancellation and queue capacity.
