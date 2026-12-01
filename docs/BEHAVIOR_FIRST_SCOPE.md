# Behavior-first development scope

## Active focus

The behavior-first line prioritizes heterogeneous combat coordination: sensing, communication, target relay, role allocation, target-loss search, formation selection, and species-aware movement. Advanced Zombie resource collection and nest engineering are paused.

## Paused and archived Zombie systems

The SERVER master switch `zombieColonyEngineeringEnabled` defaults to **OFF in normal worlds** and gates Zombie obstacle breaking/bridging, nest founding and lifecycle, resource mining/harvesting, berry foraging, hunting, hauling, Spider resource scouting, and connected nest growth.

The resource-oriented `SwarmNestPheromoneField` and `SwarmZombiePheromoneExploreGoal` remain available in the archive snapshot but are not registered as active goals on the tactical work line. They must not guide food, timber, soil, or other resource searches while the resource system is paused.

The complete resource/engineering snapshot is preserved on:
- `archive/zombie-ant-colony-2026-11-02`
- `archive/zombie-resource-gathering-2026-11-02`

Existing Nest Core blocks are not deleted. Their lifecycle remains paused until the master switch is deliberately re-enabled.

## Exploration that remains active

Combat SEARCH is independent of nest resource pheromones. The core system continues to use target-scoped observations, confidence decay, rotating capability sectors, same-target regrouping, and reacquisition metrics.

A separate `SwarmSearchTrailField` remembers only locations where an agent actually reached a search waypoint. It is bounded, short-lived, dimension-local, and keyed by the last-known target. It discourages repeated coverage of the same search area; it does not discover resources, scan remote chunks, or reveal a live target position.

## Bee colony retained intact

The Bee system remains separate from hostile-mob nests:
- `BeeFlowerMemory`: bounded memory of genuinely observed vanilla flower sites;
- `BeeFlowerEvents` and recruitment policy: local flower knowledge sharing;
- `BeeHiveEvents` and growth policy: vanilla hive expansion;
- independent SERVER switches `beeFlowerRecruitmentEnabled` and `beeConnectedHiveGrowthEnabled`.

These Bee features are not controlled by `zombieColonyEngineeringEnabled`. The Bee module and its tests should be validated before it is merged to `main`. Bee flower memory is an observation-sharing model, not a claim that the mod simulates literal insect pheromone chemistry.

## Re-enabling Zombie colony engineering

Set `zombieColonyEngineeringEnabled=true`, then enable only the individual Zombie options needed for a controlled test world. The Bee settings and combat-search system are independent.

GameTest runs explicitly default the master switch ON so archived-system regression fixtures can continue to exercise the Zombie code. Normal runtime defaults it OFF.


## Combat-first execution update — 2026-12-01

### Paused work

- Bee optimization is paused. This branch does not change Bee behavior, Bee memory, Bee task allocation, hive growth, or Bee animations.
- PR #86 and PR #91 remain drafts. Do not merge either PR wholesale: both mix combat/navigation work with Bee lifecycle or colony-presentation changes. Extract only individually reviewed combat features.
- Zombie resource gathering, hauling, nest lifecycle, and engineering remain OFF in the combat-first profile.

### Runtime switches and task allocation

- The Engineering control page now exposes the Zombie colony master switch separately from the obstacle-breaking/bridging sub-switch.
- Turning the master OFF also turns OFF the engineering sub-switch and the nest/resource subfeatures. The explicit playtest OFF command and panel action now turn OFF the master as well; playtest ON remains an explicit opt-in for disposable worlds.
- Dynamic division of labor stays enabled for combat. SEARCH, FLANK, BREACH, RANGED_SUPPORT, and RESERVE remain available. ENGINEERING and MATERIAL receive zero demand unless a blocked route actually needs the engineering layer.
- The master switch does not disable ordinary combat search, target relay, formation planning, or native Minecraft attack goals.

### Tactical and navigation increments

- `INTERCEPT` is added for a fresh, high-confidence observation of a fast-moving target. Its lead is bounded and only adjusts observation-backed game waypoints.
- Tactical pattern hysteresis defaults to 12 ticks, preventing brief noisy observations from repeatedly switching between STANDARD, SWEEP, SURROUND, and INTERCEPT. The hysteresis state resets when the tracked target changes.
- Spiders may prefer native `WallClimberNavigation` over a horizontal detour only when a locally measured 2–5 block wall has clear landing headroom in an already loaded chunk. Other species retain their existing route profiles.
- These additions do not change damage, attack eligibility, target acquisition, Creeper fuse behavior, Skeleton projectile behavior, or vanilla melee handoff.

### Next combat-only milestones

1. Review and isolate collective observation fusion from PR #91, preserving source timestamps and confidence gates.
2. Add session-local player movement/style adaptation with bounded effects on formation geometry only.
3. If local task auctions are adopted, explicitly exclude ENGINEERING and MATERIAL while the colony master is OFF.
4. Validate mixed Zombie/Skeleton/Spider/Creeper groups in Runtime GameTests and a disposable in-world playtest, including walls, uneven terrain, target loss, and fast target movement.

