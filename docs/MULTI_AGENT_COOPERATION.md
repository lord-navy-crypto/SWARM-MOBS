# SWARM-MOBS: Heterogeneous Multi-Agent Cooperation

## Architecture

SWARM-MOBS uses a hybrid decentralized architecture:

1. **Persistent capability variant** — a Zombie receives a deterministic functional profile from its entity UUID. Current profiles: Generalist, Scout, Pathfinder, Relay, and Recovery.
2. **Dynamic specialization** — the existing local allocator chooses a temporary task from current demand, capability, experience, distance, and local task occupancy. A capability variant is not a permanent command rank.
3. **Local shared memory** — agents exchange bounded last-known observations with age/confidence decay, configurable latency, and deterministic packet loss.
4. **Closed-loop execution** — movement proposals are checked against loaded Minecraft terrain and navigation acceptance; failed progress updates local recovery memory.
5. **Deterministic fallback** — no external model is required for normal operation. Optional local AI remains a bounded high-level advisory layer.

## Functional Zombie variants

| Variant | Runtime specialization |
|---|---|
| Generalist | Balanced baseline profile |
| Scout | Wider local observation and larger stale-information search radius; higher SEARCH-task capability |
| Pathfinder | Prefers less congested locally verified navigation candidates without increasing path-query count |
| Relay | Extends its own communication radius so it can receive and forward nearby agents' observations |
| Recovery | Stronger cohesion weighting to help a dispersed group re-form |

Variants are assigned from the persistent entity UUID, so they do not reshuffle every tick or require random-number generation. Their multipliers are immutable and bounded. This first implementation is a functional AI variant layer on vanilla Zombie entities; custom render models and textures are a separate presentation task.

## Cooperation rules

- No permanent global squad commander is required.
- Local peers negotiate task coverage using deterministic capability-aware bids.
- Search work is biased toward agents with stronger sensing/search profiles.
- Relays bridge local communication neighborhoods; stale observations still lose confidence.
- A task is not considered complete merely because it was assigned: navigation and execution feedback remain authoritative.
- All live Minecraft world/entity/navigation access stays on the logical server thread. Only independent development/CI jobs and pure immutable calculations are parallelized.

## Performance constraints

- Existing staggered planning cadence is preserved.
- Existing neighbor cap and shared path-evidence budget remain authoritative.
- Variant lookup is a small UUID hash with no per-tick object allocation.
- Variants adjust existing calculations; they do not add extra entity scans or extra path queries.
- Per-PR CI runs compile, focused policy tests, and one focused runtime GameTest in parallel. The full legacy GameTest suite remains available through manual workflow dispatch.

## Research grounding

The design draws on heterogeneous multi-robot task allocation, decentralized coordination under communication constraints, task-and-motion planning, and proactive capability-based collaboration. It deliberately uses deterministic, bounded components rather than launching one large language model per Minecraft entity.


## Role-aware route diversity

- The base planner assigns target-relative game roles (front, left, right, rear, ranged support); these roles remain distinct from vanilla attack behavior.
- In dense, directly observed same-target encounters, Assault and Spider flank roles may select a short side lane relative to their own planned approach vector. This avoids sending every role through the same crowded corridor.
- The lane choice uses only the existing local same-target peer snapshot, a stable slot tie-break, and the existing side-memory hysteresis.
- Loaded-block checks validate the two candidate waypoints. Native Minecraft navigation still decides whether the route is actually traversable; no additional path-evidence query is introduced.
- The applied crowd waypoint uses the same agent-to-destination approach axis as those checks, so the final movement target is the candidate that was actually validated.
- Ranged-support and Creeper breacher movement remain on their dedicated policies so lane diversion cannot disrupt support spacing or staged movement.


## Cross-species route coordination

- Same-target members of every archetype contribute to local traffic occupancy, rather than only peers of the moving mob's own species.
- The route choice receives the mob's actual tactical role. Left and right flank roles prefer different candidate sides; front, rear, and ranged roles use deterministic complementary preferences.
- Existing accepted lane memory wins a one-peer difference to prevent oscillation. A role preference yields when its side is materially more crowded.
- Skeleton candidates still require both a clear friendly-fire corridor and a verified support shot. Creeper fuse/staging exclusions and native attack handoffs remain unchanged.
- All peer data is taken from the already acquired local same-target snapshot. No additional world-wide entity scan or pathfinding query is introduced.
