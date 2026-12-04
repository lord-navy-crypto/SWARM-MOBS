# Player Hunter — elite player-hunting commander

## Design intent
Player Hunters are rare equipped humanoid elites layered over the existing
heterogeneous Swarm navigation, target sharing, squad geometry and role allocation.
They complement rather than replace the Zombie, Skeleton, Spider and Creeper brains.

## Current implementation
- Rare Overworld monster spawn: weight 1, group size 1–2.
- The first entity in a natural spawn pack is leader; leaders relay their current
  player target to nearby supported Swarm members.
- 46 health, reinforced armor, faster movement, increased follow range and
  knockback resistance.
- Random partial chain/iron/gold armor, sword or axe, shield, bow, arrows,
  healing and slowness potions, with a chance of ender pearls and buckets.
- Bounded 12-slot arsenal; collects useful dropped gear and equips armor into empty slots.
- Axe against a blocking player, bow at range, sword for ordinary close combat.
- Offhand shield against armed opponents; shield lowers at immediate melee distance.
- Potion throwing, self-healing, flank teleport, emergency water-bucket use,
  and tightly contained temporary lava traps.
- Collision-safe hitbox forms: standard, crouched, slim, crawling and swimming.
- 6-tick tactical decisions, 20-tick pickup scan and 30-tick leader commands.

## Safety boundaries
Water and lava are only placed in a one-block cell with a solid floor and four
solid sides; temporary source blocks are removed on expiry and the corresponding
bucket is recovered when possible. The AI does not freely pour lava across terrain
or build arbitrary structures. Ender pearl use selects a safe flank and teleports
the hunter; it does not pretend a player-only pearl projectile can teleport a mob.

This first release does not implement player inventory crafting, block mining,
bridging, elytra flight, totems, or full crossbow/trident mechanics. Those are
separate bounded tactical modules.

## Validation policy
Per request, no large-scale or stress testing is part of this feature. Validation
is limited to compilation, focused unit tests and targeted runtime GameTests.
