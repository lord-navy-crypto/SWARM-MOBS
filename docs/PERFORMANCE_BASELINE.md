# Swarm Mobs — performance baseline for v0.13

This file defines a reproducible performance experiment. It does **not** claim
measured speedups from the neighbor/congestion refactor; those must be measured.

## Test matrix

For each test, compare both Swarm enabled and disabled, using the same world,
difficulty, entity distribution, render distance, simulation distance and seed.

| Entities | Scenarios | Test tier |
| ---: | --- | --- |
| 10 | open field, dense walls, small base | smoke |
| 50 | open field, dense walls, small base | normal |
| 100 | open field, dense walls, small base | normal |
| 200 | open field, dense walls, small base | normal |
| 300 | open field, dense walls, small base | heavy |
| 500 | open field, dense walls, small base | stress |
| 1,000 | open field, dense walls, small base | isolated stress |

Capture 3 independent runs per row after warmup. The 500- and 1,000-agent
tiers should run in a dedicated test world with a fixed simulation distance;
do not force-load additional chunks merely to reach the target count. Record
the actual supported-agent count at the start and end of each run, because
despawns and chunk unloading can invalidate a nominal spawn count.

## Measurements

- Mean / p95 server MSPT and whether sustained TPS drops below 20
- CPU profile (including `SwarmMobEvents.onEntityTick`,
  `SwarmApproachGoal.localObstacleAvoidance`,
  `chooseRecoveryWaypoint` and Minecraft PathNavigation)
- Number of path queries, obstacle detours and recovery failures from the
  built-in experiment telemetry
- Observed navigation correctness, combat handoff, engineering tasks and
  communication delivery under identical scenarios

## Profile collection

Use Minecraft's debug profiler (F3 + L) when supported in the test environment.
Preserve profile archives for before/after comparison.

Do not estimate speedups from successful CI alone; CI tests validate behavior,
not frame-time, MSPT, or load scaling.

## Performance design in this branch

- One entity-index query per swarm planning cycle supplies movement and
  communication peers. Each channel still applies its own radius and cap.
- One conservative entity-index query per obstacle/recovery planning episode
  supplies positions for all candidate congestion scores.
- An expanded geometry envelope fixes previously missed peers near far-side
  candidate waypoints.

## Next optimization gate

Measure path creation cost before imposing new per-tick budgets. Global budgets
must be fair between mobs, avoid path-starvation, and preserve combat/engineering
fallback. Never run live world/pathfinding access off the server thread.

## Path evidence budget (next v0.13 increment)

- The server-level option `navPathEvidenceBudgetPerTick` defaults to 96
  **reserved candidate slots per dimension per game tick** (8..512).
- Obstacle avoidance probes four local candidate positions and recovery probes
  up to six. **Only terrain-passable candidates** reserve path-evidence slots;
  already-blocked candidates never consume quota or call `createPath`.
  A fully blocked candidate set also skips its congestion entity scan.
- Reservations still happen atomically for all candidate positions requiring
  evidence; tokens are an upper bound on explicit `createPath` calls and not
  a direct measurement of CPU time.
- When an episode cannot reserve its full candidate set, the whole episode is
  deferred. It does not assert false feasibility, inflate recovery failure
  metrics, or execute an unbounded partial set.
- FIFO waiting priority prevents newly arriving agents from indefinitely
  bypassing already deferred agents. Inactive waiter entries expire.
- The Cloth Navigation tab displays this tick's reservations, queue length,
  and lifetime grant/deferral counters; the existing experiment Path Queries
  field still tracks actual explicit evidence calls.
- This quota does **not** cover vanilla path work initiated by
  `PathNavigation.moveTo` or other Minecraft AI goals. Those require
  separate profiling before attempting to throttle them.

## Navigation command deduplication

The `SwarmApproachGoal` still refreshes its local tactical state, but it
avoids issuing a redundant `PathNavigation.moveTo` when the commanded
position and movement speed are effectively unchanged.

- Significant destination changes (>0.25 horizontal blocks or >0.5 Y blocks)
  and speed changes (>0.05) issue a fresh command immediately.
- When navigation reports completion (including a failed path), unchanged
  destinations are retried no more frequently than every 8 ticks.
- While an existing path is active, unchanged destinations refresh at least
  every 20 ticks to account for dynamic terrain.
- Starting a new SwarmApproachGoal always issues a fresh movement request.
- Combat handoff remains under the same existing GoalSelector conditions.
- The Cloth Navigation tab now reports navigation commands issued/skipped,
  completed-path retries and active-path periodic refreshes. These are
  behavioral diagnostics and do not directly measure milliseconds saved.

Benchmark before/after with the same moving-player trajectory and a blocked
wall case. A change in path-call counts alone does not prove higher TPS; verify
that it does not delay reactive steering or trapped-mob recovery.

## Budget-denial navigation correctness (follow-up fix)

- A denied obstacle-evidence reservation now defers the **entire movement
  update** instead of falling back to a new unverified direct route through
  the blocked forward probe. An already-active path is left untouched.
- Recovery budget deferrals remain distinct from recovery failures.
- A waiting mob cancels its queued demand when its obstacle disappears,
  all candidate locations are terrain-blocked (no path evidence needed), its
  recovery set is empty, or its movement goal is stopped.
- The Runtime GameTest intentionally saturates the evidence budget in front
  of a real block wall and verifies that denial cannot issue a new movement
  command or publish fabricated path feasibility data.

The queue cancellation protects other mobs' reserved capacity; it is not a
Minecraft vanilla-pathfinding rate limit. If no existing path is active, the
agent can stay still until quota becomes available on a subsequent tick.

## Target-scoped tactical coordination

Physical neighbors are not automatically tactical teammates when multiple
players are present. We now split the local peer set:

- **Physical neighbors**: all supported nearby peers continue to participate
  in collision-aware steering (separation, cohesion and alignment).
- **Communication neighbors**: all in-range peers may still relay observations,
  with existing latency/dropout/sensing rules unchanged.
- **Tactical squad**: only peers whose current remembered target UUID matches
  this agent's selected target UUID influence capability-based formation slots,
  composition/breacher standoff, fire-support lane selection, role/task
  saturation, and same-capability search sector counts.

Null target UUIDs never form squads. This avoids a Skeleton shifting its
support lane due to a nearby Creeper attacking a *different* player. It also
keeps role assignments from another player's unrelated fight from crowding
the squad's allocation.

This does **not** prevent target observations from moving between local
agents: the ordinary message pipeline may still cause a mob to switch
targets, at which point it joins the new target's local tactical squad.

## Live dual-player tactical isolation regression

The `swarm_runtime_two_player_squads` Minecraft GameTest now creates
**two independent fake players** (unique usernames) plus live Skeleton,
Zombie, and Creeper entities. It checks two consecutive real planning phases:

1. Skeleton and Zombie initially perceive player A while Creeper perceives
   player B. The Skeleton's tactical peer count must be one, with **zero**
   same-target breachers, even though Creeper is a nearby physical neighbor.
   Creeper initially has zero same-target allies.
2. Player B becomes Spectator without leaving the loaded GameTest region.
   All three monsters should select the remaining eligible player A, and the
   resulting tactical squad should contain two peers per member. Skeleton
   should then report one same-target Creeper breacher.

Movement-speed zero keeps each member positioned consistently for sensing
and target-composition assertions. Live `EntityTickEvent.Post` planning,
attachments, fake player validity and actual entity neighborhoods are used.

Runtime Command Center -> Coordination now reports:
- `liveTacticalAlliedAgents`: count of live swarm members who currently
  have at least one **same-target** local peer.
- `liveTacticalPeerLinks`: sum of directed local same-target peer observations
  (a pair observed in both directions counts as two).
- `liveTacticalBreacherSupport`: number of members with at least one
  same-target nearby breacher; different-target Creepers do not count.

This diagnostic is not an absolute count of disconnected squads: agents
sharing one target far apart might belong to different local subgroups.

## Player target churn and squad hysteresis (v0.13)

A mob's formation slot, pending tactical role, and temporary task lease now
belong to **one selected player target UUID**. When that UUID changes:

- Formation slot and tactical role hysteresis are reinitialized for the new
  squad immediately (no inherited 12-30 tick hold from the old player).
- Old temporary task/specialization leases are released, allowing the new
  target to assign a suitable Spider flank or Zombie engineering role.
- Accumulated task experience and lifetime reassignment counters are retained.
- Unchanged target UUIDs preserve ordinary anti-jitter hysteresis.
- When target memory is forgotten, old tactical squad counters and binding
  clear together.

For nearby visible players, direct observation also applies a **15% linear
distance retention window**: if the already directly observed incumbent is
still visible and remains within 1.15x the closest player's range, the mob
keeps its current target instead of oscillating from tiny distance reversals.
A competing player substantially closer wins immediately, and any invisible,
spectator, creative-mode or absent incumbent loses this preference.

This does not pin a target forever, override sensing dropout, or force mobs
to act on exact positions from relayed observations. The policy is limited
to the direct visible-player selection path.

## Optional server-wide tick sampling

Operator commands: `/swarmmobs performance start` resets and enables a new
sample; `/swarmmobs performance status` reads it; `/swarmmobs performance stop`
freezes the sample for inspection. The sampler is off by default, lives only on
the logical server, and does not alter entity behavior.

The first report is the elapsed wall-clock interval between
NeoForge ServerTickEvent.Pre and Post, not the inter-tick sleep or isolated mod
CPU time. Its listener ordering can omit work outside those event boundaries.
The most recent 1,200 completed server-tick samples are retained (about 60
seconds at 20 TPS).

The report also measures the duration of this mod's
`SwarmMobEvents.onEntityTick` handler for supported, alive server-side mobs.
It reports the total number of sampled handler calls and the rolling mean,
nearest-rank p95, and maximum across the most recent 1,200 entity-handler
samples. This is a direct measurement of this one event listener's wall time,
not total Swarm CPU, vanilla goal execution, other mod hooks, or server MSPT.
When sampling is off, the per-entity path returns before `System.nanoTime()`
and before the per-server session lookup. Starting or stopping mid-tick
discards any partial server-tick sample; a handler sample interrupted by stop
is discarded. Repeat comparable measurements with the same world and settings,
after warmup.

## Vanilla bee cooperative construction

The opt-in bee hive extension still requires a full occupied parent hive,
full honey, loaded free space and the existing mobGriefing permission. Each
successful construction spends four of the five vanilla honey levels and
retains one. A new hive does not clone occupants or inventory. Candidate sites
may not occupy the parent's entrance and must have an air, fluid-free new
entrance in the inherited facing direction. No chunks are force loaded.
Flower and neighboring hive counts now share a single 9x3x9 scan, saturating
at the existing score caps (8 and 4). This cuts the per-candidate block-read
upper bound from 486 to 243 for these resource scans, excluding other checks;
actual CPU savings require measurement. Four bee memory/policy test classes
are included in focused CI. This does not implement a separate wax inventory
or new crafting recipe; it improves the existing vanilla-honey construction.

Bee flower sharing now counts at most one observation per sampled nectar-bearing
phase, rather than treating repeated samples of a worker carrying the same nectar
as independent evidence. A nectar-free sample reopens eligibility. The per-level
UUID cache is bounded to 4,096 active observations; a cache eviction may permit a
repeated observation, and short trips between 100-tick samples may be missed.
This remains evidence of nectar collection, not proof of hive delivery. Vanilla
pollination, honey delivery, movement and inventory remain authoritative.

## Opt-in honeycomb production

`beeHoneycombProductionEnabled = true` enables a small vanilla-item production
recipe. A full-honey hive below occupant capacity may spend four honey levels
for one physical honeycomb item, keeping one level. A full-occupancy hive
reserves its honey for expansion if growth is enabled; it does not fall through
to production if its construction site is blocked. Empty/partly occupied hives
can produce only when an external living Bee with that loaded home reaches the
existing 400-tick hive cycle. Growth and production share the same claim gate.
The existing nearby-player, mobGriefing, fire and optional shelter gates remain.
An obstructed entrance or nearby uncollected honeycomb defers production. Debit
precedes item spawn; a rejected spawn attempts to restore the original state
only if the hive still has the debited state. No new item or persistent virtual
inventory is introduced. This is an experimental game recipe, not a simulation
of real honeybee metabolism. Runtime verification is required before release.

## Event-driven passive-animal herd alerts

`herdAlertEnabled` (default false) installs a vanilla PanicGoal adapter for
pigs, cows and sheep, but no longer makes every eligible animal repeatedly
scan its neighborhood. A real positive-damage event or a burning animal
publishes one local, same-species, line-of-sight alert. The source is
coalesced for 20 ticks; each recipient receives a transient UUID-only signal
with a 40-tick expiry. The PanicGoal performs an O(1) signal lookup and then
uses vanilla panic navigation. Signals are bounded to 4,096 per dimension;
expired signals are removed when checked, and oldest entries are evicted on
overflow. No hostile target is assigned, no attack is added, and no blocks or
chunks are modified/loaded. The original vanilla breeding and other goals
remain installed. The system is limited to passive livestock, not villagers
or illagers. Runtime GameTest verifies actual damage-event fanout to visible
same-species peers and isolation from another species. The event fanout still
performs one bounded local entity query per source incident; it is not a
zero-cost or globally rate-limited operation.

## Optional livestock self-defense game mechanic

`herdDefenseEnabled` defaults to false and is independent of herd alerts. Adult
vanilla pigs, cows and sheep can return a small immediate vanilla mob damage
hit to a living non-animal entity that just directly damaged them and remains
within two blocks. No attack target is assigned, no pursuit, navigation,
projectile response, ally recruitment or attack on another Animal is added.
Creative/spectator players, dead animals, NoAI entities and babies are excluded.
A 40-tick cooldown per animal is stored transiently with weak keys, and the
cooldown is reserved before emitting damage to guard against re-entrant events.
The response uses ordinary vanilla damage handling and can be rejected by game
rules or immunity. This is a configurable fictional Minecraft mechanic, not a
model of real animal behavior. Unit tests cover the pure eligibility policy;
actual health changes require a dedicated runtime GameTest.

## Optional livestock and wild wolf social recovery

`herdSocialRecoveryEnabled` (default false) records real positive damage
on pigs, cows, sheep and wolves with weak entity keys. No attacker identity or
position is retained. After a 60-tick quiet period, a recent event remains
eligible for a short idle social visit until age 200 ticks. Same-species visible
peers may approach using vanilla navigation and stop within three blocks; visits
end within 40 ticks or earlier if either animal becomes unavailable. Active
panic, fire, breeding, riding, combat and tame-wolf owner behavior take
precedence. No group aggression or change to vanilla wolf retaliation is added.
Queries are staggered and no more frequent than once per 40 ticks per eligible
animal; they only inspect local loaded entities. At most one navigation request
is made per visit. Memory is transient, not saved in world NBT. Unit tests cover
age, cooldown and distance gates; a live movement GameTest is still needed.

Social recovery now uses a per-level transient visit board: at most two
concurrent optional social visits per receiving animal and 256 active visits
per dimension. Reservations expire after 40 ticks and release on goal stop
or failed navigation. UUID-only records retain no entities. Each visitor
remembers up to eight recent peer incidents until the existing incident
expiry, avoiding alternating between two already visited peers. These limits
apply only to the optional calm recovery goal; ordinary wandering, breeding,
vanilla panic and wolf behavior are not restricted. The board uses bounded
maps, and cleanup is shared at most once per game tick. These are design
bounds, not measured MSPT improvements. Dedicated movement tests remain open.

## Event-driven social recovery index

Social recovery now skips local entity queries entirely when the loaded
server dimension has no recoverable incident for the visitor's species.
The UUID-only index holds at most 4096 recent incidents per dimension;
its species set is rebuilt only after a report, expiry/maturity deadline,
or clock reset. The optional goal retains its staggered 40-tick sampling
and visit admission limits. Expired incidents are removed on access; an
unloaded animal can leave a short-lived hint, never a world or entity reference.
`/swarmmobs performance herd` reports cumulative scan and skipped-sample counts
for the command source dimension. These counts concern only social recovery,
not the separate panic goal or whole server. The focused runtime test records
a real sheep damage event and checks maturity and expiry; it does not validate
actual group movement. No CPU or TPS improvement is claimed without benchmarks.

## Fair per-dimension social query budget

The optional social recovery goal now has a hard cap of eight local entity
scans per dimension per game tick, shared across supported species. A scan is
eligible only when the event index reports a same-species incident in its
quiet recovery window. When the cap is exhausted, that animal defers its next
attempt to the next game tick rather than waiting another full 40-tick sample
period; this prevents a permanently denied deterministic sampling cohort.
No-event skips, granted local scans and budget deferrals are separately
reported by `/swarmmobs performance herd`. The cap controls only this mod's
explicit local social-recovery queries; it does not throttle vanilla sensing,
PanicGoal, PathNavigation, or other entity queries. It is a bounded work
budget, not a measured MSPT improvement. Unit tests cover cap, tick rollover
and backwards-clock reset.

## FIFO fairness for the social-recovery query budget

A per-tick cap alone can starve entities when the entity tick order is stable.
The social-recovery budget now maintains a bounded FIFO waiter set (maximum
4,096 UUIDs, 200-tick inactivity expiry). Once any waiter exists, newly
arriving requesters join behind it; a granted requester is removed, and
ineligible/no-event requesters cancel their reservation. This preserves the
per-dimension cap of eight scans per tick while rotating opportunities across
ticks. The waiter set stores UUIDs and last-seen ticks only, never entity
references. The performance herd command also reports current queue length.
This fairness mechanism is limited to optional social-recovery scans; it does
not schedule vanilla AI or PathNavigation. Unit tests cover stable-order
starvation, FIFO service, cancellation, expiry, clock reset and memory bounds.

The `/swarmmobs performance herd` report includes the current number of unexpired herd-alert signals alongside the social-recovery query budget and FIFO waiters. The signal count is cleaned on report; it is not a CPU-time measurement.
