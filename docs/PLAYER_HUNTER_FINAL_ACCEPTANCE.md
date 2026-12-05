# Player Hunter — final enhancement, acceptance and user-test handoff

**Date:** 2026-12-05  
**Minecraft:** 1.21.1 · NeoForge · Java 21  
**Feature PR:** https://github.com/lord-navy-crypto/SWARM-MOBS/pull/93  
**Acceptance follow-up:** https://github.com/lord-navy-crypto/SWARM-MOBS/pull/94  
**Accepted source head:** `b553d03a7706c358bf759d68be338e6f976200f3`

## 1. Final feature scope

Player Hunter is a rare, player-like elite hostile mob that operates as a commander within the existing heterogeneous SWARM-MOBS system. It reuses the existing swarm communication, target relay and combat-role framework rather than creating a parallel AI stack.

### Entity and equipment
- Rare Overworld elite spawn and group-leader behavior.
- 46 health and a bounded 12-slot arsenal.
- Partial armor, sword/axe, bow, shield, arrows, healing/slowness potions, ender pearls, buckets, crossbow, trident and mace.
- Real dropped-item pickup and bounded equipment upgrades.
- Full-inventory exchanges remain all-or-nothing; equipment is not silently deleted.
- Group target relay integrates with existing heterogeneous Zombie/Skeleton/Spider/Creeper agents.

### Adaptive forms
- Standard, crouched, slim, crawling and swimming forms.
- Collision-safe transitions test the proposed body dimensions before changing pose.
- Form identity synchronizes to clients and is restored through save/load.

### Player-aware combat
- Observes visible sprinting, retreating, strafing, airborne movement, shield use and ranged-weapon state.
- Chooses axe against shield users, bow for distant/evasive targets, and sword for ordinary close combat.
- Bounded predictive bow/trident aim; no hidden target-state tracking.
- Native crossbow loading/shooting and projectile components, including actual reserve-arrow accounting.
- Normal, tipped and spectral arrows; spare trident is transferred to a recoverable projectile while preserving a melee backup.
- Mace descending strike now applies the vanilla `MaceItem.getAttackDamageBonus` result with base damage in one damage event.
- Healing and utility actions use validated inventory resources and separate bounded cooldowns.
- Retreat, flank, ally firing-lane checks and rally/pickup assignments remain bounded.

### Survival and safety
- Healing potion contents are checked before consumption.
- Golden apple, totem, shield restoration and target-independent healing.
- Water-bucket fall rescue requires actual water contact; no remote fall-distance reset.
- Temporary fluids respect mobGriefing, use supported loaded cells, and are cleaned up without creating buckets.
- No arbitrary mining, bridging, player crafting, elytra, artificial mace jumps, Riptide or invented Loyalty return.

## 2. Visual/equipment approach

The entity uses Minecraft's native Zombie renderer and actual equipped vanilla armor, shield, bow, crossbow, trident and mace item models. The Hunter's visual identity is carried by its visible equipment and synchronized body forms. This avoids introducing a second custom player-model pipeline or unverified placeholder textures.

## 3. Corrections found during final acceptance

The first Phase 6 runtime acceptance run found two real failures:
1. The descending-mace path used inherited Zombie `doHurtTarget`, which did not invoke the player weapon-bonus hook. It now calls vanilla `MaceItem.getAttackDamageBonus` and applies the resulting total in one damage event. Durability and fall-distance reset occur only after a successful hit.
2. The original trident test used a mock-player fixture whose line-of-sight was blocked by the GameTest setup. The final transfer test uses a real server-side living target in the test volume, clears the test volume above the floor, asserts range and line-of-sight, and verifies that the thrown spear is recoverable and not duplicated. A separate mock-player close-range check remains.

No failing test was removed or skipped.

## 4. Final automated acceptance

GitHub Actions run #1132: https://github.com/lord-navy-crypto/SWARM-MOBS/actions/runs/47489438347

| Gate | Result |
|---|---|
| Java 21 compilation | PASS |
| Focused unit tests | PASS |
| Required runtime GameTests | **26/26 PASS** |
| JAR packaging | PASS |
| Custom Nest Core asset verification | PASS |
| JAR artifact upload | PASS |

### Build artifact
- Name: `swarm-mobs-b553d03a7706c358bf759d68be338e6f976200f3`
- Latest PR build run #1136 artifact ID: `15921280976`
- Latest artifact SHA-256: `fe47a16460db3d6e149fb15b16f864eac38895a7975b6bd55a4863760deae555`
- Download: https://github.com/lord-navy-crypto/SWARM-MOBS/actions/runs/47491940311/artifacts/15921280976
- The same source-level 26/26 GameTest, compile and packaging gates passed on the latest PR head.
- Download through the run's Artifacts section: https://github.com/lord-navy-crypto/SWARM-MOBS/actions/runs/47489438347

## 5. User-side test checklist

Use a disposable new world and the artifact above.

1. Confirm the rare spawn rate and inspect the Hunter's armor, held items and body-form appearance.
2. Observe sword/axe switching against ordinary targets and shield-bearing players.
3. Test bow aim against moving targets, including sprinting and strafing.
4. Test crossbow loading, charged-projectile persistence, tipped/spectral arrows and actual arrow consumption.
5. Test the spare trident throw, pickup/recovery, melee backup and no-duplicate behavior.
6. Test a real descending mace strike, including a non-falling ordinary mace hit.
7. Test healing potions, golden apples, totems, shield recovery and cooldown pacing.
8. Test safe water-bucket fall rescue and temporary-fluid cleanup with mobGriefing both enabled and disabled.
9. Test crouch/slim/crawl/swim form changes in tight spaces and around collision obstacles.
10. Test group leadership, target relay, mixed Zombie/Skeleton/Spider/Creeper coordination and target reacquisition.
11. Save/reload and unload/reload the world; verify form, arsenal and cooldown persistence.
12. Test multiplayer visibility, equipment synchronization, projectile ownership and damage attribution.

## 6. Acceptance boundary

**Automated server-side acceptance: passed.**  
**Client, multiplayer and survival-balance acceptance: pending user testing.**

The automated tests do not prove visual polish, natural spawn frequency across many seeds, long-duration balance or all modpack compatibility combinations. Keep PR #94 and the underlying Player Hunter PR #93 as drafts until those user-side checks are complete.
