# Adaptive Minecraft Swarm Tactics — playtest specification

These tactics apply ONLY to NPC monsters in **Minecraft**. They do not
implement real-world military actions or add any real-world targeting.
The behavior is purely local, bounded and restricted to game entities.

## What actually changes

Prior to this branch, combat formations use a fixed reference from the
observed player's facing direction. That made Spiders appear to stand beside
the player and Zombies converge as a single group.

The new `SwarmAdaptiveTacticsPolicy` chooses a game-specific spatial pattern:

- **SWEEP**: at least three members locally share a *recent* target observation,
  and observed Minecraft-player movement is significant but plausible.
  The formation axis aligns to the observed target-motion direction.
  Spider FLANK_LEFT / FLANK_RIGHT waypoints can move up to 2 blocks ahead
  of that trajectory. Zombie flanking waypoints move only half as far.
  This creates different movement paths from a direct frontal chase.
- **SURROUND**: same-target group is at least three, target is nearly still,
  and observation is recent. The planned formation axis follows the measured
  vector from the same-target group's centroid toward the target. Assigned
  roles occupy different local geometrical positions. One assault Zombie
  assigned REAR_PRESSURE can try a bounded route to the *other side* of
  the stationary observed target (at most 3 blocks beyond the target).
  It is a genuine navigational waypoint, not an instant teleport or a
  special attack. Spiders occupy the sides and the Creeper/Skeleton
  vanilla attack handoffs remain unchanged.
- **STANDARD**: solo/pair, stale target information, disabled division of
  labor, low confidence or unrealistic velocity. Retain the prior formation
  behavior and regular vanilla movement/attack handoffs.
- **SEARCH**: relayed, low-confidence observations continue through the
  existing bounded search controller, rather than using stale precise
  pursuit geometry.

This is **not** an artificial round-based mechanic: on each scheduled local
planning event, patterns follow the newest allowed local observations. No
global controller, teleportation, new attacks, faster fuse or free resources.

Existing Skeleton ranged corridors and the vanilla bow handoff remain.
There is one important cross-species interaction fix: when a **same-target**
Zombie/Creeper occupies the Skeleton's *current* two-dimensional firing
corridor, the Skeleton keeps its swarm MOVE goal instead of yielding movement
to the bow. Once the teammate clears that corridor, the ordinary vanilla bow
goal may run. This uses the already sampled local teammate positions; there
is no extra every-tick entity search in the bow Goal and it does not change
projectile damage or aiming.

Creeper explosion timing and Zombie safe-yield Goals remain unchanged.
Observed movement is bounded; Skeletons and Creepers do NOT gain the new
waypoint lead offsets.

## Practical experiment

Start a **new disposable test world** using the development build. Ensure
`Swarm master` and `Division of labor` are enabled in the Command Center.
For combat observations the player must be in Survival/Adventure (Creative
and Spectator players are intentionally not attack targets).

Run commands with operator permission:

```mcfunction
/swarmmobs debug spawn 12
/swarmmobs inspect
/swarmmobs group
```

1. First, stand still and verify the nearest agent reports
   `tacticalPattern=SURROUND` after local target observations have reached
   a group of at least three. Zombies and Spiders should use nonidentical
   planned waypoints.
2. Move laterally for a sustained few seconds; an agent that observes
   recent movement may report `tacticalPattern=SWEEP`. Check its
   `role`, `destination` and tactical pattern through `inspect`.
3. Hide behind blocks to interrupt direct observation: when target
   confidence is too low, it should fall back to `STANDARD` or
   `SEARCH`, not track the player perfectly through walls.
4. Spawn one Skeleton and Creeper with Zombies and Spiders.
   Confirm vanilla bow shooting and fuse still work and aren't blocked by
   the movement-policy change.
5. Repeat with 2, 4, 12 and 24 monsters; measure TPS/MSPT separately from
   path geometry, rather than inferring performance from visual impressions.

Only local same-target peers contribute to the tactic. The ordinary
neighbor separation/controller still considers nearby different-target mobs
for collision avoidance.

## Automated evidence and limits

Pure-policy JUnit cases cover stationary target geometry, directional
movement, ability-specific lead offsets, bounded displacement, no phantom
envelopment for solos/pairs, stale observation rejection and invalid values.

Unit tests and GameTests alone do NOT establish that the formation is
visually convincing on arbitrary Minecraft terrain or that it wins fights.
Manual tests should assess actual navigation progress, line-of-sight
handoffs and multi-agent state transitions rather than purely the mode names.

### Search coverage signal semantics

Search-trail cells represent whether an area was recently visited, not how
many 40-tick samples happened while an agent stood there. A cell can be
refreshed only once per 120 ticks; repeated samples inside that interval do
not stack its strength. A valid revisit refreshes one normalized signal, which
then decays with the existing 360-tick half-life. This prevents stationary
agents or overlapping sampling schedules from making one waypoint appear
artificially more explored than it is.

### Terrain-verified short lateral corridors

A passable endpoint is not enough to justify a tactical side-step: a wall,
water strip or missing floor can lie between the existing waypoint and the
candidate. Crowd decongestion, cross-species lane spacing, Zombie bow-lane
yield and Skeleton short sidesteps now sample the short lateral segment
before adopting it. The probe is capped at 4 blocks, uses at most 7 sample
points at 0.75-block spacing, and checks only already-loaded blocks at the
mob's current feet height. A failed or over-budget probe rejects only the
optional side-step; the original destination and vanilla navigation remain
available. A focused server GameTest also verifies that an intermediate wall
and a missing floor each invalidate an otherwise clear candidate endpoint. This is a conservative local safety filter, not a replacement
for Minecraft PathNavigation or a full terrain path search.

### Species-isolated route failure memory

Path rejection is evidence about a particular locomotion class, not proof that
every species cannot traverse that location. Route failures are now shared
within the same archetype (ASSAULT, RANGED_SUPPORT, FLANKER, BREACHER) instead
of being pooled across all mobs. A Spider's rejected route therefore cannot
blacklist a Zombie's candidate, while other Spiders can still learn from that
failure. Successful accepted movement clears only the matching archetype's
evidence. Each partition retains the existing short expiry, repeated-failure
threshold and bounded 2,048-entry memory; the total ceiling is 8,192 entries
per loaded server level. This changes route-memory scope only, not vanilla
navigation, attack behavior or path-query budgets.

### Route-failure-aware flank replacement

A flank is no longer counted as covered merely because a Spider still carries
the FLANK_LEFT or FLANK_RIGHT label. Two consecutive rejected Minecraft PLAN
commands on distinct game ticks for the same role within 80 ticks mark that
member's current flank as temporarily unavailable. Duplicate callbacks in
one tick do not inflate the streak. Nearby same-target assault members use the
existing deterministic UUID-ranked coverage rule to fill the vacancy. One
rejection is insufficient, a successful PLAN clears the streak, and target
or movement-episode changes clear the role-specific feedback. This adds no
entity scans and does not change target selection or vanilla attack handoffs.

### Failure-source-aware route memory and Spider flank recovery

Route memory now uses three independent dimensions: locomotion archetype, failure
source, and already-tested block position. A rejected `createPath` evidence
sample and a rejected `PathNavigation.moveTo` command no longer combine into
one repeated-failure streak. Each archetype retains at most 2,048 records across
both sources; all four archetypes together remain capped at 8,192. A successful
accepted route clears both source records only for the matching archetype and
cell. Budget-deferred probes and locally blocked geometry are not recorded as
navigation failures.

A Spider with two distinct-tick rejected PLAN commands can try the opposite
flank once when no healthy same-target Spider already covers it. If the alternate
side is occupied, or the recovery attempt also fails, the Spider changes to
REAR_PRESSURE so another eligible mob can fill the vacant flank. Simultaneous
same-side failed Spiders use UUID order to avoid duplicate replacement. The
existing local same-target peer snapshot is reused; no additional entity scan
or path query is introduced. Target changes, movement-task changes, and an
accepted navigation command clear the per-agent recovery episode.

Unit tests cover source separation, species isolation, bounded capacity,
deterministic Spider recovery and task/target reset. A dedicated NeoForge
GameTest exercises the server-level registry with real Spider, Zombie,
Skeleton and Creeper entities. This does not claim measured TPS improvement;
scale profiling remains a separate acceptance step.

### Navigation feedback hardening

The route cache now performs periodic cleanup rather than a full scan on each lookup. Individual entries still expire exactly, successful-cell invalidation removes only the known source keys, and out-of-order samples cannot erase newer evidence. Recovery roles have an 80-tick lease independent of command acceptance. Target/task changes clear the lease; search and stale observation reset encounter geometry. These are implementation changes, not measured server speedups. The previous 20-mob test freezes movement and therefore proves planning geometry only, not completed paths or in-world arrival.

### Live moving scale fixtures

Focused NeoForge GameTests now include distinct 20/50/100 entity fixtures in a generated 32x4x32 arena. Native mob movement is enabled. Each test measures real displacement, active navigation, proximity to the current plan, path-evidence counters, role changes, and server-wide tick durations. Reports are emitted as SWARM_LIVE_SCALE lines. These are short load smoke tests, not controlled long-run TPS benchmarks or proof of completion of a particular encounter pattern; nearCurrentPlan is a sampled proximity measurement. No artificial path responses or movement speed overrides are used.

### Physical waypoint completion telemetry

The native moveTo acceptance and measured physical arrival are separate counters. The execution tracker observes the mob's real XYZ position after a command has been accepted, counts a matching waypoint once per episode, and clears obsolete pending waypoints on goal/target resets or rejection. It does not query pathfinders or alter combat eligibility. The 20/50/100 fixtures emit both counters; an arrival within the configured local tolerance is not equivalent to tactical success. This is an acceptance and debugging foundation, not a claim that every requested encounter behavior has been implemented.

### Scale-test instrumentation and hot-path allocation reduction

The live 20/50/100 fixtures now run 200 ticks rather than 80, print the tick-sampler snapshot while the sampler is still active, and emit per-species movement/navigation/arrival counters. This makes it easier to distinguish a fast-moving Zombie cohort from a stalled Skeleton cohort. The combat planner's alignment calculation no longer allocates a temporary list each planning update and ignores non-finite velocity samples. The bounded local role-coverage roster now deduplicates eligible Assault IDs with a small scan rather than allocating a HashSet per agent update. These are allocation reductions by code inspection; no measured CPU saving is claimed until a before/after controlled benchmark is run.

### Failed Zombie flank recovery

A Zombie/Assault agent that receives repeated real Minecraft PLAN navigation failures while assigned to a flank now attempts one alternate flank. A healthy same-target Spider or Zombie already on that side wins; competing failed flankers use UUID order so only one takes the vacant lane. If the alternate route also fails, or another agent owns the side, the failed Zombie falls back to rear pressure. A short recovery-role lease prevents immediate oscillation after the first accepted command. Engineering/material workers are excluded, and ordinary vanilla melee/targeting remains unchanged.

### Runtime verification of failed Zombie flank reassignment

The focused NeoForge GameTest suite now seeds two distinct navigation rejection observations on a real Zombie's left-flank assignment, then verifies that the live server planner switches it to the open right flank and retains that recovery role lease. The 20/50/100 scale fixture also reports formation-slot and specialization switches alongside tactical role changes, allowing role churn to be attributed to the underlying assignment layer rather than guessed from aggregate counts.

### Specialization candidate hysteresis

Task/specialization replacement now has two independent gates: the existing minimum assignment hold and a new candidate-stability window (default 12 ticks). A replacement task must remain unchanged across that window before it can commit; if the candidate oscillates or returns to the current task, the pending replacement is reset. Urgent combat-role recovery remains on its separate faster path. The live 20/50/100 diagnostics expose specialization and role switch counts so the next server run can quantify whether this reduces assignment churn.

### Spider role-change urgency correction

Ordinary Spider lane balancing now uses the configured role hysteresis instead of being incorrectly classified as an urgent vacancy. Only an actual failed-route Spider recovery bypasses the normal hold (using the existing short recovery window). This should reduce role churn when the locally observed Spider roster changes, without slowing a Spider that must abandon a repeatedly rejected flank.

### Stable tactical role ownership

Ordinary peer arrivals/departures no longer cause already assigned Spider flankers to swap sides. An established Zombie front anchor or healthy flank is also retained; a Zombie only leaves a flank when a healthy Spider now occupies that exact side, and then it moves to the opposite side only if that side is genuinely vacant. Ordinary role allocation uses the full configured hysteresis; only an observed failed-navigation recovery uses the shorter urgent window. This makes the assignment decentralized but sticky rather than recomputing every mob's identity from a changing local roster.

### Role lease correctness follow-up

Stable role ownership is subordinate to an intentional specialization change. A Zombie whose flank is covered by a healthy Spider yields that lane, but only the lowest-UUID eligible Zombie on the displaced side may claim the newly vacant opposite flank; peers fall back to rear pressure rather than piling into one lane.

### Native path-rejection recovery acceptance test

A second Zombie recovery GameTest now builds a sealed, three-block-high room and sends a real Zombie toward a player outside it. The test observes two rejected native `PathNavigation.moveTo` commands, waits through the same retry backoff used in gameplay, and then checks that the server-side planner moves the Zombie from left flank to right flank and holds that role. It does not seed or fake the failure counter.

### Native navigation stall memory

Minecraft may accept a partial `PathNavigation` path even when the destination is unreachable. The movement goal now treats a full stuck window with insufficient physical displacement and a distant destination as a third, independent failure source: `NAVIGATION_STALLED`. It records the destination cell in the per-archetype route memory and adds one role-specific failure observation per stuck window. A budget-deferred recovery probe is not counted repeatedly on every tick; the next observation window starts fresh.

### Acceptance versus physical success

A `PathNavigation.moveTo` acceptance is no longer treated as proof that a route succeeded. It clears only prior native-command-rejection evidence. The `NAVIGATION_STALLED` and path-evidence records remain until the mob physically reaches the accepted waypoint, at which point the execution tracker clears all evidence for that cell. This prevents an accepted partial path from erasing the very stall evidence needed for recovery.

### Directional movement-progress detection

The no-progress watchdog now compares net reduction in distance to the same sampled destination, not just raw displacement. If a native partial path has ended and the mob is sliding along an obstacle without getting closer, that is classified as a stall. Lateral movement while a native path is still active is not by itself a failure. Destination shifts larger than 1.5 blocks reset the sample so a changing plan is not mistaken for a blocked route.

### Isolated execution evidence acceptance

The native accepted-route stall fixture now isolates the movement goal on a real stationary Zombie with a genuine native accepted path and an ordinary-height waypoint, and checks the exact `NAVIGATION_STALLED` cause at that cell. It deliberately does not claim autonomous flank reassignment: a separate server test exercises the role planner after two seeded failure observations. A feasible vertical path probe clears only path-query rejection evidence; only physical arrival clears all causes. Directional progress uses the same sampled waypoint at both ends of the observation window. The focused workflow also explicitly includes the directional-progress unit tests.
