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
