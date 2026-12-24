# Player Hunter + Swarm Engineering Next Generation

**Planning baseline:** Player Hunter acceptance branch `feature/player-hunter-final-acceptance-2026-12-05`  
**Base commit:** `0ebea10b0a8f1f4795552ac1056a1b3c635b06b1`  
**Target branch:** `feature/player-hunter-swarm-engineering-2026-12-24`  
**Runtime:** Minecraft 1.21.1 · NeoForge 21.1.x · Java 21

This roadmap is an implementation contract, not a claim that the work below is already complete. The Player Hunter remains the first delivery priority. All later intelligence features must be built on bounded, measurable runtime budgets.

## Product priorities

1. Finish Player Hunter's user-visible acceptance and correctness before expanding its combat feature set.
2. Harden performance without weakening vanilla combat handoffs or server-thread safety.
3. Build more capable decentralized task allocation and communication.
4. Add compact local environmental understanding.
5. Add bounded experience and learning from observed outcomes.
6. Add in-game performance and behavior observability.
7. Validate the combined system through reproducible scenarios and controlled performance comparisons.

## Phase 0 — Player Hunter completion (first)

### Automated acceptance already evidenced
The Player Hunter final acceptance record reports Java 21 compilation, focused unit tests, 26/26 required runtime GameTests, JAR packaging and asset verification passing on the accepted Phase 6 source line. The follow-up acceptance branch also records a successful CI run.

### Remaining release gates
- Client rendering: armor, held equipment, pose transitions, ranged animation and collision dimensions.
- Multiplayer: synchronized forms/equipment, projectile ownership, damage attribution and target relay.
- Survival balance: natural spawn frequency, equipment quality, potion frequency, damage, survivability and drops.
- Save/unload/reload: form, bounded arsenal and all cooldown invariants.
- Compatibility: representative modded entity and combat environments.

Do not label Player Hunter release-ready until these user-side checks are recorded. Preserve vanilla eligibility, attack, projectile and Creeper fuse behavior. Do not add unrestricted mining, bridging, crafting, elytra, artificial jumps or invented projectile enchantment behavior.

## Phase 1 — Performance engineering (must precede broader AI)

### Runtime invariants
- All live Minecraft world, entity, navigation and block-state access stays on the logical server thread.
- Background work may only process immutable snapshots or pure data; it must never read or mutate live world state.
- No unbounded queues, caches, histories, neighbor lists or per-agent task backlogs.
- No synchronous model/network inference on a game tick.
- Critical vanilla combat and safety handoffs must never wait for optional swarm planning.
- When a budget is exhausted, defer optional work; never fabricate a path result or silently convert an unmeasured route into success/failure.

### Performance Governor
Introduce a server-level governor with explicit, observable operating modes:
- NORMAL: normal configured planning budgets.
- CONSTRAINED: reduce optional sensing, prediction, learning and long-range coordination work.
- CRITICAL: stop optional learning/visualization and defer noncritical planning; preserve immediate vanilla combat and safety behavior.

Use hysteresis and minimum dwell time to avoid mode oscillation. Derive pressure from sampled tick timings and Swarm-owned work separately; never describe total server tick time as mod CPU time.

### Scheduling and budgets
- Retain and centralize the existing path-query budget and staggered planner cadence.
- Add bounded budgets for neighbor selection, terrain probes, tactical reassignment, experience updates and debug visualization.
- Prioritize immediate survival/combat, then close-range coordination, then local navigation, then search/learning/visualization.
- Use per-level round-robin scheduling so one dimension or dense cluster cannot monopolize all optional work.
- Use stable bounded top-k selection, immutable cached profiles and allocation-light scratch structures.
- Add counters for granted/deferred work, queue age, cache occupancy, evictions and budget exhaustion.

### Performance acceptance
- Establish matched OFF / baseline / feature-enabled measurements.
- Record mean, P95 and max MSPT; server tick P95; Swarm handler time; active agent count; path queries; neighbor probes; deferred work; heap/allocation and GC observations where available.
- Test 10 / 25 / 50 / 100 supported agents in a disposable test world, plus idle, combat, search, dense terrain and fault-injection scenarios.
- Report measurements and hardware/runtime conditions. Do not claim a percentage improvement without a matched before/after profile.
- No stress test is to run in the user's ordinary survival world.

## Phase 2 — Decentralized decision-making

Build on existing local communication, target confidence decay, task bids and role hysteresis rather than replacing them with a central omniscient controller.

- Capability- and cost-aware local task bids.
- Short-lived task leases with deterministic tie-breaking and expiry.
- Duplicate-work suppression and bounded reservation memory.
- Local quorum/confirmation only for tasks that need it; avoid global consensus per tick.
- Reassignment hysteresis and minimum commitment windows.
- Graceful degradation under latency, packet loss, stale observations and agent loss.
- Separate observed facts, inferred intent and predictions in data structures and telemetry.
- Keep target knowledge constrained by line-of-sight observations and received messages; no hidden live player tracking.

Metrics: task completion, duplicate assignments, reassignment churn, message cost, stale-message ratio, reacquisition time and task lease expiry.

## Phase 3 — Environmental understanding

Implement compact, local, expiring environmental memory rather than a world-scale map.

- Local traversability categories: clear, blocked, unsupported, hazardous, unknown.
- Risk/cost estimates for drops, water, narrow passages, congestion and vertical transitions.
- Short-lived route outcomes keyed to coarse local cells and agent/species capability.
- Confidence decay and invalidation when the destination or nearby terrain changes.
- Reuse existing loaded-chunk and local-probe rules; never load chunks to satisfy AI curiosity.
- Avoid expensive raycasts and path queries when a cheap local test is sufficient.
- Species-specific interpretation: Spider climbing opportunities, Skeleton firing lanes, Zombie ground routes and Creeper safe fuse approach.

Metrics: route success, repeated failed-site rate, detour length, probe cost, fall/entrapment incidents and memory occupancy.

## Phase 4 — Bounded learning and experience

Start with deterministic online statistics, not a neural network.

- Exponentially weighted success/failure estimates for local route classes and task outcomes.
- Small bounded per-agent/per-squad experience caches with TTL, capacity and eviction policy.
- Update only from verified outcomes; do not reward a task merely because it was issued.
- Confidence-aware adaptation with conservative learning rates and hard safety bounds.
- Keep learning disabled or shadow-only in CRITICAL mode.
- Seeded deterministic experiments so results can be reproduced.
- Add reset/export controls for experiments; no cross-world player tracking.

Learning may adjust bounded utility weights or task preferences only. It may not bypass line-of-sight, collision, loaded-chunk, vanilla attack, fluid, inventory or resource-accounting guards.

## Phase 5 — Performance and behavior observability

Extend the existing sampler, experiment snapshots, inspect/group commands and control panel.

### Performance view
- Server tick mean/P95/max and >50 ms count.
- Swarm handler mean/P95/max, clearly distinguished from server-wide tick time.
- Governor mode and reason.
- Per-budget used/available/deferred counts.
- Path-query reservations, waiters and queue age.
- Active agents by species/dimension; bounded cache and experience occupancy.
- Optional debug sampling OFF by default.

### Behavior view
- Player Hunter phase, selected weapon/utility/maneuver and reason codes.
- Last directly observed target age and confidence.
- Current task, lease expiry, role and pending reassignment.
- Navigation mode, issued waypoint, progress evidence and fallback cause.
- Communication accepted/delivered/dropped and message age.
- Environmental memory summary and verified experience updates.

Use server-authored values only. UI must not display invented/mock telemetry. Keep particle debugging opt-in and rate-limited.

## Engineering disciplines required throughout

### Real-time systems
Bound worst-case work, prioritize safety-critical behavior, use deadlines/budgets, and defer optional work without blocking the game loop.

### Distributed systems
Assume messages can be delayed, duplicated, dropped or stale. Use bounded leases, idempotent updates, deterministic tie-breaks and explicit lifecycle cleanup.

### Systems engineering
Maintain requirements-to-tests traceability, explicit invariants, failure-mode analysis, staged rollout, reproducible builds and rollback-safe feature flags.

### Verification
For each feature: pure policy unit tests, state/lifecycle tests, targeted Minecraft GameTests, build/JAR verification, then disposable-world client/multiplayer acceptance. Run the full suite at integration milestones and retain failing baseline evidence.

## Non-goals / guardrails

- No large language model or remote inference in the tick loop.
- No full-world scanning or chunk loading for AI.
- No unbounded global blackboard or all-to-all message broadcast.
- No feature that trades away vanilla combat correctness for tactical cleverness.
- No claims of performance gains without matched profiling.
- No automatic enablement of expensive experimental features in existing survival worlds.


## Phase 0.5 — first runtime integration pass (2026-12-24)

The following runtime foundations have now been added on the feature branch:

- Player Hunter combat-brain execution is sampled in a bounded 40-entry duration window. Every 20 brain updates, a per-Hunter governor evaluates its own measured P95 and changes only optional work cadence (adaptive form checks, pickup/equipment maintenance and encounter coordination). The combat brain remains on its existing six-tick cadence. This is a local per-Hunter pressure signal, not a claim about total server performance.
- Player Hunter records a bounded, expiring local observation of the next traversability cell, including hazardous and blocked states. The observation is exposed in tactical inspection; it does not scan or load chunks.
- Verified descending-mace hit outcomes feed bounded experience statistics. Once confidence is sufficiently high, a consistently poor mace outcome can suppress that weapon choice in later decisions. No speculative projectile launch is counted as a confirmed hit.
- Encounter role allocation now deterministically assigns a leader, one ranged-support member, one flanker and recovery members from the same candidate set. A flanker receives a bounded flank maneuver only when visibility, squad size, range and cooldown constraints permit.
- `/swarmmobs hunterstatus` reports the nearest Hunter's role, squad, selected weapon/utility, maneuver, decision reason, age of last direct observation, local environment memory, local brain P95, governor mode and mace learning statistics.

These are first runtime integrations, not the finished system. Remaining work includes server-wide governor integration, richer player movement/terrain experience, per-task distributed leases in the live encounter, broader behavior telemetry, in-game dashboard presentation and stress profiling. The next acceptance pass must confirm the new code compiles, all policy tests pass, runtime GameTests pass and the JAR packages successfully.

## Definition of done

A phase is complete only when its code is integrated, tests pass on the exact head commit, JAR packaging succeeds, telemetry exposes its behavior/cost, and the relevant in-world acceptance checklist is recorded. A roadmap document or green compile alone is not implementation completion.

## Phase 0.6 — perception and coordination hardening (2026-12-25)

- Custom tactical evaluation now stops when the player is not directly visible; retained observation age is diagnostic only. Vanilla navigation and target goals remain in control. Local form checks use facing rather than hidden target coordinates.
- Reset squad decisions on target changes before evaluating maneuvers. Personal retreat takes precedence over role preferences; recoverers and wounded hunters cannot be assigned an optional flank. Ranged support can use a usable crossbow as well as a bow.
- Local role capability evaluation selects at most 12 members (including self), using a bounded priority queue. Views may differ; the engine's spatial query still enumerates local candidates.
- Level-local bounded destination leases (128 cells, 25 ticks) prevent duplicate optional flank destinations. Release on rejected paths and goal stop; expiry handles unload/removal. Emergency retreat does not depend on lease capacity.
- Fresh loaded-cell checks distinguish hazards, obstruction, unsupported floors and unknown cells; a separate short-lived failed-path cache suppresses repeated optional path queries. Candidate paths still use vanilla navigation. Successful arrival requires actual proximity to the issued destination; interruptions are not treated as failures.
- Verified path rejection and arrival update bounded online statistics; sufficient evidence may lengthen optional flank cooldown from 60 to 120 ticks. CRITICAL disables optional flank path searches and learning, but not retreat or mace attacks.
- Server and handler P95 snapshots are cached once per 20 sampled ticks; per-Hunter reads are constant-time. Optional startup work is staggered by entity ID. Existing core combat and fall-rescue cadence is preserved.
- Hunter status adds actual held equipment, route query/rejection/arrival/interruption counts, lease conflicts, cache sizes and experience estimates. These are diagnostics, not yet a server-wide per-budget profiler.

New policy regression tests cover retreat precedence, visibility/cooldown gating, leadership fallback, sample caps and deterministic selection with synthetic 10/25/50/100-member inputs, and confidence-gated cooldown adaptation. Synthetic policy tests do not substitute for measured in-world performance or multiplayer acceptance.
