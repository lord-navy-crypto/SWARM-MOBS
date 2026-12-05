# Player Hunter — elite player-hunting commander

## Phase 1: elite entity
- Rare Overworld spawn, group leader and target relay into the existing Swarm.
- 46 health, reinforced armor and a bounded 12-slot arsenal.
- Random partial armor, sword/axe, bow, shield, arrows, healing/slowness potions,
  ender pearls, and bucket utilities.
- Collision-safe standard, crouched, slim, crawling and swimming body forms.

## Phase 2: predictive PvP brain
- Reads observable sprinting, retreating, strafing, airborne movement, shield use,
  ranged-weapon draw state, and whether the opponent is aiming at the hunter.
- Selects an axe against shield users, bow against distant or evasive targets,
  and sword for close ordinary combat.
- Predictive bow aim uses the existing bounded TargetPredictionPolicy with a
  short lead horizon and a strict spatial cap.
- Switches to the strongest available sword/axe tier rather than only recognizing
  iron and stone equipment; bow use requires actual arrow reserves.
- Upgrades armor by material tier and remaining durability, preserving the
  replaced piece in the bounded arsenal.
- Validates healing potions by their potion contents before consuming them.
- Adds action-specific utility cooldowns to prevent repeated item use attempts.
- Water-bucket fall rescue searches only a short loaded, supported landing column;
  fall protection now requires actual water contact (Phase 3).
- Bucket recovery requires a real empty bucket, preventing item creation during
  temporary-fluid cleanup.

## Safety boundaries
- Lava is used only in a contained cell and is avoided when the target is in water.
- Temporary fluid sources are tracked and removed after their short lifetime.
- No arbitrary block mining, bridging, player inventory crafting or elytra.
- No large-scale stress testing; use compile, focused policy tests and targeted
  runtime GameTests.

## Phase 3: arsenal, survival and tactical positioning
- Crossbow: interruptible 25-tick charge plus recovery; spends stored arrows,
  uses bounded predictive aim and refuses a shot through an ally's current firing lane.
  This was a custom single-arrow cadence, superseded by native loading in Phase 5.
- Trident is selected for underwater melee; mace for close unshielded combat.
  Mid-range throwing and descending melee are introduced in Phase 5; no Riptide.
- Equipment score incorporates wear and a small enchanted-item bonus. Direct
  slot exchanges work even with all 12 slots occupied.
- Gold apples and held totems extend survival; healing works without a target,
  uses a separate cooldown from offensive items, and restores the shield once healthy.
- Low health triggers brief path-checked retreat; shield users trigger a lateral
  repositioning attempt. Failed paths fall back to normal navigation.
- Offensive utilities and rally cues require line of sight. Rally assignments are
  capped at 12 and do not overwrite living targets; pickup is capped at eight per pass.
- Fluid placement respects mobGriefing and uses contained, loaded cells only.
  Water cancels fall damage through actual contact, not remote placement.
- Added focused policy cases and a runtime full-arsenal/targetless-healing test.

## Phase 4: synchronization and persistent invariants
- Synchronizes the five-form identity through entity data so the client receives
  the same collision dimensions as the server. Expansion checks the proposed
  standing-sized bounding box before changing pose or position.
- Save/load restores pose, arsenal and bounded survival, offense and maneuver
  cooldowns. Unloading cannot reset cooldowns to bypass item pacing.
- Failed splash projectile insertion restores the stored potion; firing-lane
  checks also apply to thrown slowness potions.
- Additional GameTests cover real crossbow shot resource accounting, pose round-trip, blocked expansion and cooldown
  persistence.

## Phase 5: native ranged weapon handling and engagement memory
- Crossbows use native charged-projectile components, charge duration and
  shooting, including native projectile enchantment logic. One reserve arrow
  is committed per successful load; a loaded crossbow retains its projectile
  across blocked shots, switching equipment and save/load.
- Bows accept normal, tipped and spectral arrows from the bounded inventory.
  Native crossbow shooting uses direct targeting; bows and spare tridents retain
  the bounded predictive aim.
- A spare unenchanted trident may be thrown at visible mid-range targets,
  preserving a backup melee weapon. One real spear transfers to a recoverable
  projectile with wear. No invented Loyalty return or Riptide movement.
- Mace selection and a descending strike window use genuine falling movement
  and the native melee attack; no artificial flight or generated elevation.
- Per-opponent movement evidence debounces single-sample retreat/strafing,
  expires on lost visibility or target changes, and supplies a bounded retreat
  hysteresis window.
- Crossbow and descending-strike cooldowns persist across save/load.
- Additional native-enchantment and descending-mace damage GameTests exercise
  the behavior against real item components and living entities, not only policy.

## Phase 6: combat acceptance corrections
- The first complete runtime acceptance run exposed two failures: the trident fixture sat exactly on the minimum range boundary, and the mob's inherited `doHurtTarget` path did not invoke the held MaceItem's player-weapon damage-bonus hook.
- The descending strike now calls the vanilla `MaceItem.getAttackDamageBonus` calculation and applies base plus smash bonus in one damage event. It only consumes durability and resets fall distance after a successful hit.
- The trident acceptance fixture uses a real server-side living target for projectile transfer, keeps it inside the GameTest volume, clears the test volume above its floor, asserts line of sight/range, and searches a wider bounded area for the spawned recoverable projectile.
- The test also verifies the vanilla falling-smash precondition rather than assuming that a negative vertical velocity alone is sufficient.

## Visual and equipment presentation
- Player Hunter intentionally uses Minecraft's native Zombie renderer and actual equipped vanilla armor, shield, bow, crossbow, trident and mace item models. Its visual identity comes from its changing loadout and body form; it does not depend on placeholder external textures or a second custom player-model pipeline.
- Equipment remains server-authoritative. Form identity is synchronized, while actual armor and held items use the normal entity equipment synchronization/rendering path.

## Acceptance gates
- [x] Java 21 compilation and focused unit tests on the original Phase 6 head.
- [x] Identify the two failing runtime cases from the exact GitHub Actions logs.
- [x] Re-run focused GameTests after the Phase 6 corrections.
- [x] Confirm all 26 required Player Hunter/runtime GameTests pass and the JAR packaging job completes.
- [ ] User-side client check: verify armor/weapon appearance, pose transitions, ranged animation, and multiplayer synchronization.
- [ ] Balance check in a disposable survival world: spawn rarity, group size, potion frequency, damage and equipment drop rates.

A green CI run is necessary but not a substitute for client visuals, multiplayer behavior, or survival balance. Do not label the feature release-ready until those user-side checks are complete.


## Final CI acceptance — 2026-12-05
- Accepted source head: `b553d03a7706c358bf759d68be338e6f976200f3`.
- GitHub Actions run #1132: https://github.com/lord-navy-crypto/SWARM-MOBS/actions/runs/47489438347
- Java 21 compile: passed.
- Focused unit tests: passed.
- Runtime GameTests: **26/26 required tests passed**.
- JAR packaging and custom Nest Core asset verification: passed.
- Build artifact: `swarm-mobs-b553d03a7706c358bf759d68be338e6f976200f3`, artifact ID `15920320582`, SHA-256 `23309996616ae8b24d832bb77b1b603fa9ca060bddecf6b10e039611c7d9adc6`.
- This proves the targeted server-side behavior and package integrity. Client visuals, multiplayer synchronization, spawn rarity and survival balance remain user-side checks.
