# Changelog

## 1.20.1-0.1.18-beta

- `/df restore square <size>` accepts an optional explicit center block position, so operators can define the map bounds without traveling to its center.

## 1.20.1-0.1.17-beta

- Added `/df restore square <size>` to select a centered square restoration area without setting two corners; supports maps up to 8,000 by 8,000 blocks.
- Expanded the area bound while keeping block-change tracking, so untouched terrain is not scanned or snapshotted.

## 1.20.1-0.1.16-beta

- Objective matches begin with every sector controlled by defenders.
- Default attacker tickets increased to 250; each sector attackers fully capture adds 70 tickets. Ticket configuration supports 1-10,000, and old default 150-ticket worlds migrate to 250.

## 1.20.1-0.1.15-beta

- Objective vehicles now queue respawns for terminal removals reported as either killed or discarded, retry blocked/unavailable spawns, and notify their team when destroyed and respawned.
- Ground vehicles can follow nearby team routes before acquiring an enemy, join at the nearest recorded waypoint, and stay on the selected route even when they spot an enemy.
- Search & Destroy vehicles remain braked during pre-round freeze.

## 1.20.1-0.1.14-beta

- Fixed `/df configure vehicles attackers|defenders <0-4>` and `/df vehiclepath stop` command registration.
- Stuck match vehicles now count blocked teammate routes toward recovery and replan instead of braking indefinitely.
- Aircraft and ground vehicles respawn 40 seconds after destruction during Objective matches; ground vehicle counts remain independently configurable per team.
- Objective matches deploy at least two RPG-7 anti-armor NPCs per team, preserve their role on respawn, and prioritize armored targets; precision-role units prioritize enemy anti-armor NPCs.
- Objective player deaths now preserve inventory, show the KIA state, and respawn near a controlled sector; match termination restores players who were in KIA.

## 1.20.1-0.1.13-beta

- Added per-team Objective ground-vehicle counts (0-4), without changing the separate aircraft spawn.
- Improved ground-vehicle spawn spacing and side-passing to reduce vehicle pileups in narrow lanes.
- Objective-mode NPCs now keep moving toward the active sector even while engaging enemies; respawn placements avoid occupied spaces over a wider search area.
- Objective aircraft prioritize enemy ground vehicles and units in the most contested sector, and respawn 30 seconds after being destroyed.

## 1.20.1-0.1.12-beta

- Replaced player-height objective ground outlines with fixed-height sky markers showing each sector's name and initial.
- Sector markers use neutral, attacker, or defender colors based on capture progress; bomb sites and pending sector positions also use stable-height tags.
- Added `/df sector list` and `/df sector remove <name>`; sectors cannot be removed during an active match.

## 1.20.1-0.1.11-beta

- Removed the 10-second vehicle movement delay.
- Vehicles now steer around teammates in their path instead of remaining braked, and no longer enter a timed stuck hold.
- Search & Destroy bots prioritize movement to their objective while outside the site, even when enemies are nearby.
- Spread match AI spawn positions and avoid placing units in occupied spaces where possible.

## 1.20.1-0.1.10-beta

- Added a 10-second movement delay after match vehicles first receive driver control.
- Match vehicles brake when a teammate is directly ahead, reducing friendly run-over collisions.
- Added separate attacker and defender route collections with independent names and automatic route selection.
- Existing saved routes are migrated to both teams when the world data is loaded.

## 1.20.1-0.1.9-beta

- Fixed crash (ArrayIndexOutOfBounds) when clearing dropped items at the end of a Search and Destroy round.
- Match vehicles search a wider area, prioritize hostile armored vehicles, and can target unassigned SuperbWarfare vehicles.
- Capture arena block changes before writes, including direct world changes from modded explosions.
- Retry incomplete arena restoration and preserve its snapshot instead of losing recovery data.

## 1.20.1-0.1.8-beta

- Fixed NPE in LivingHurtEvent handler when damage source entity is null.
- Added saved custom vehicle routes, recordable with `/df vehiclepath start <name>` and `/df vehiclepath stop`.
- Match ground vehicles can select a nearby recorded route toward their current target.
