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
  it does not reset fall distance unless a water source was actually placed.
- Bucket recovery requires a real empty bucket, preventing item creation during
  temporary-fluid cleanup.

## Safety boundaries
- Lava is used only in a contained cell and is avoided when the target is in water.
- Temporary fluid sources are tracked and removed after their short lifetime.
- No arbitrary block mining, bridging, player inventory crafting, elytra or totems.
- No large-scale stress testing; use compile, focused policy tests and targeted
  runtime GameTests.
