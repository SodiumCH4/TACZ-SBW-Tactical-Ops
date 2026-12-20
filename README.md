![image](https://media.forgecdn.net/attachments/description/null/description_00e4c902-0376-49f9-9654-c572b118a7d2.png)


<p align="center">
  <a href="https://modrinth.com/mod/simple-enemy">
    <img alt="modrinth" height="56" src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/available/modrinth_vector.svg">
  </a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/tacz-simple-enemy">
    <img alt="curseforge" height="56" src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/available/curseforge_vector.svg">
  </a>
  <a href="https://github.com/NekoYuni/Simple-Enemy-Mod-Public">
    <img alt="github" height="56" src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy-minimal/available/github_vector.svg">
  </a>
</p>


***

![image](https://media.forgecdn.net/attachments/description/null/description_825149a3-bc69-4274-91f0-252ce64c97aa.png)

**\[SEM\] Simple Enemy Mod** is an Addon that works with TaCZ and adds NPCs to the game equipped with weapons from the latter mod, with the goal of balancing the presence of weapons in the game. Now you will have a reason to carry a weapon.

> **Warning:** Simple Enemy Mod is in early development, which is why it might contain bugs. I highly recommend backing up your worlds to avoid any issues.

***

## **Quick Users Guide**

> Recruiting
> 
> *   Use a _Recruit Table_ to recruit a PMC Unit, or use a spawn egg.
> *   If you use a spawn egg, **Right-Click** the NPC to recruit them.
> 
> Orders
> 
> *   Open the _Commander Menu_ with **Ctrl + C**.
> *   Select the units and send your order.
> 
> Inventory
> 
> *   Press **Shift + Right-Click** on the NPC.

***

![image](https://media.forgecdn.net/attachments/description/null/description_d4b741ad-f194-4766-be08-f870a9795eab.png)

*   **Minecraft Forge:** 47.4.0+
*   **Dependency:** TaCZ 1.1.7+
*   **Recommended:** Cloth Config 11.1.136

***

![image](https://media.forgecdn.net/attachments/description/null/description_826bfe63-ca1b-466f-bdca-c494040a00e2.png)

### Factions

3 Factions that will dominate the Minecraft world:

*   Russian Soldiers
*   American Soldiers
*   Recruitable Allied Soldiers

### Advanced Soldier Behavior

*   Long, Mid, and Close-range combat tactics
*   Cover system
*   Flanking system
*   Squad Leader and Member system

### Allies

Soldiers who, for a couple of emeralds, will help you forge the resistance.

*   **Recruit Table:** **Right-click** the block with **16 Emeralds** to recruit an Allied Soldier!
*   **Inventory Management:** **Shift + Right Click** on your ally to edit their customizable inventory.
*   Perfectly integrated for survival mode
*   Customizable inventories
*   Support for most TaCZ weapons
*   Support for Vanilla, Forge, and Gecko 4.4.6 armors

### Commander Menu

Take control of the battlefield. Press **Ctrl + C** to open the menu and give orders to your allies directly:

*   Follow Me
*   Hold Position
*   Free Fire
*   Ceasefire
*   Attack that Target
*   Formation Column
*   Formation Wedge

### Event-based Spawn System

Spawns are based on different dynamic events that occur in-game:

*   Squad patrols
*   Distant firefights for atmosphere
*   Soldier spawns in Villages and Mines

### Commands

*   `/sem event (name of the event) active (True / False)` To Disable or Enable a specific spawnEvent
*   `/sem event (name of the event) spawn` To Force a spawnEvent

***

![image](https://media.forgecdn.net/attachments/description/null/description_9b5cf376-be3e-46cd-aa76-10988d88e169.png)

### Config File

Too easy? Don't worry, you can adjust the soldiers' behavior through the mod's config file! You can edit:

*   Basic entity attributes
*   Engagement range
*   Render distance
*   Soldier accuracy
*   Amount of shots per burst
*   Cooldowns between bursts
*   World spawn probabilities

### Match Modes

An operator (permission level 2) configures and starts matches. `/df ui` opens the setup screen. Setup positions are
captured at your current location and saved with the world.

1. Set the lobby and team spawns:
   * `/df setspawn lobby`
   * `/df setspawn attacker`
   * `/df setspawn defender`
   * Optionally stand at the desired location facing the direction vehicles should face, then run
     `/df setvehiclespawn attackers` or `/df setvehiclespawn defenders`. Without a custom vehicle spawn,
     vehicles start 20 blocks in front of the team's match spawn. Clear a custom location with
     `/df clearvehiclespawn attackers` or `/df clearvehiclespawn defenders`.
2. Select a mode: `/df mode tdm`, `/df mode objective`, `/df mode snd`, or `/df mode breakthrough`.
3. Configure the selected mode:
   * **TDM:** optionally set the kill limit with `/df mode tdm <killLimit>`.
   * **Objective:** set `/df setobjective pos1` and `/df setobjective pos2` at opposite corners of a zone, then run
     `/df setobjective create <label>`. Zones use X/Z bounds and ignore height. Remove a zone with
     `/df sector remove <name>` and list them with `/df sector list`. Sectors are shown by fixed-height sky tags
     colored by the controlling team. Set the number of NPC bots per team with
     `/df configure objective bots <8|16|24|32>` before starting; the default is 4 bots per team. Human players are
     additional to this NPC count. Ground vehicle counts can be set independently with
     `/df configure vehicles attackers <0-4>` and `/df configure vehicles defenders <0-4>`; the default is four
     per team. This setting does not change the separate aircraft. Aircraft and ground vehicles respawn 40 seconds
     after being destroyed, with a team notice when destroyed and respawned. At least two NPCs per team carry RPG-7s
     and prioritize enemy armor; precision-role units prioritize those anti-armor NPCs. All sectors start under
     defender control. Attackers start with 250 tickets by default and gain 70 tickets for each sector fully captured;
     configure the starting tickets with `/df configure objective <tickets> <allowDestructiveWeapons>`.
   * **Search & Destroy:** set the two bomb sites with `/df snd setsite A` and `/df snd setsite B`.
     Bomb sites can only be changed while no match is active. Set the total team size, including players and NPCs,
     with `/df configure snd bots <5|8|16>` before starting; the default is 5 per side, and NPCs fill remaining slots.
   * **Breakthrough:** configure one separate bomb site with `/df breakthrough setobjective`,
     then set the required anti-air spawn area with `/df breakthrough setaa [x y z] [radius]` (no coordinates uses
     your current position; radius defaults to 24). Set a defender spawn area with
     `/df breakthrough setdefenders [x y z] [radius]`; if omitted, the normal defender spawn is used with a
     24-block default radius. The helicopter spawn is optional for the later insertion phase:
     `/df breakthrough setheli [x y z]`, with `/df breakthrough heliheight <y>` to adjust its altitude.
     Record at least two jet waypoints in the same dimension as the site and anti-air area with
     `/df breakthrough jetpath record`, fly/move through the intended route (or add points with
     `/df breakthrough jetpath addpoint [x y z]`), then `/df breakthrough jetpath save` (or `stop`).
     Use `/df breakthrough jetpath show` to sync the route to the map overlay, and `clear` to remove it.
     `/df breakthrough status` lists setup readiness. Start with `/df mode breakthrough` and
     `/df match start`. The server starts the A-10 sequence first, then stages the insertion helicopters after
     the cutscene and keeps them stationary while it retries boarding until each living attacker is confirmed aboard.
     The match start spawns the configured A-10 at the route start and two AA trucks safely
     inside the configured area, each with a seated NPC. The A-10 follows the route with scripted waypoint
     movement and smoothed rotation; waypoint altitude is raised to at least 24 blocks above terrain. It fires
     up to the configured number of real A-10 AGM-65 missiles at the truck with the configured hit chance, while
     the opening is scripted so one AA truck is disabled and the second fires the A-10 into a visible crash; the
     cutscene then fades out. Attacker players spectate a
     trailing camera following the jet during the opening sequence. `/df breakthrough skip` advances past the current cutscene/insertion phase;
     during the attack timer it ends the match in the defenders' favor. The opening ends when either aircraft or
     vehicle is destroyed, the configured jet missiles have been spent, the timeout is reached, or an operator skips
     it. The cutscene fades to black, restores attacker camera/game modes, then fades in the “OPERATION BREAKTHROUGH”
     title. A surviving AA truck remains for insertion. Transport helicopters use the configured AshVehicle model
     (falling back to `ashvehicle:uh_60`), read their seat count at runtime, and reserve the first seat for an NPC
     pilot. They follow a terrain-aware scripted route toward the objective and hover at the configured paradrop
     distance. Defender AA and Javelin units can engage them; available helicopter decoys are released against
     incoming guided missiles. AI attackers leave at 10-20 tick intervals and use SuperbWarfare's Curios parachute
     when available. Players can leave manually and their granted parachutes open automatically while falling.
     If the Curios/SuperbWarfare parachute integration is unavailable, falling speed is capped server-side.
     Attackers advance on foot toward the site; the 700-second attack timer begins on first landing. Planting,
     defusing, detonation, elimination, and the timer use the existing Search & Destroy match logic. Tune the timer
     with `breakthroughAttackSeconds` in the server match config. Use `/df breakthrough status` to see the phase,
     timers, and tracked vehicles.
4. Select the arena region to restore:
   * To select a square map without traveling to both corners, run `/df restore square 8000 <center>` for an 8,000 by
     8,000 block area centered on the supplied block position (for example, `/df restore square 8000 0 64 0`). If the
     center argument is omitted, the command's current position is used. Alternatively, run `/df restore pos1` and
     `/df restore pos2` at opposite corners, or provide explicit block coordinates, such as `/df restore pos1 100 40 100`.
   * Check the selection with `/df restore status`; clear it with `/df restore clear`. The corners define an X/Z
     footprint (their Y values are ignored) in one dimension, up to 64,000,000 columns. It must contain both team spawns
     and the active objective/bomb sites. Keep the lobby outside the region.
5. Players choose a team with `/df join attacker` or `/df join defender`.
6. Start with `/df match start`. Use `/df status` to check the match and `/df match stop` to end it early.

### Custom Vehicle Routes

Operators can record named routes for tracked and wheeled match vehicles:

1. Stand at the route's starting point and choose a team, for example
   `/df vehiclepath start attackers path1` or `/df vehiclepath start defenders path1`.
2. Walk along the street or other desired route.
3. Run `/df vehiclepath stop` to save it for the selected team. To record another path, use another name, such as
   `path2`. Use `/df vehiclepath list attackers` or `/df vehiclepath list defenders` to view that team's routes;
   `/df vehiclepath remove attackers path1` and `/df vehiclepath remove defenders path1` delete routes separately.

Routes are saved with the world and dimension. During a match, a ground vehicle within 64 blocks of any recorded
waypoint can join that route and continue toward the endpoint nearest the enemy (or the nearer endpoint if no enemy is
available). After reaching a route's endpoint, the vehicle's normal pathfinder takes over when a target is available.
Each team has its own independent set of named routes and vehicles only consider
their team's routes. Vehicles begin moving immediately and try to steer around teammates in their path. Route
recording is dimension-aware and vehicle-independent, but the current driver supports tracked and wheeled vehicles
only; aircraft route-following is not enabled yet.

Match NPCs use separated positions inside objective sectors and bomb sites, and can leave their objective route to
seek cover during combat. Vehicle damage from explosions is capped so a single blast cannot instantly eliminate a
match NPC.

Breakthrough uses `ashvehicle:mh_60m` as its default helicopter ID, `superbwarfare:a_10a` for the jet, and
`superbwarfare:lav_ad` for the anti-air vehicle. It falls back to `ashvehicle:uh_60` if the configured transport is
unavailable. The two default Javelin defenders use the optional SuperbWarfare integration. The opening jet fires the
A-10's configured `Missile` weapon, which launches the real `superbwarfare:agm_65` projectile. SuperbWarfare and
AshVehicle are soft dependencies for their respective vehicle/weapon features. Jet and helicopter movement is
scripted between recorded waypoints rather than relying on free-flight vehicle controls.

The selected region tracks changed blocks and their original block-entity data (including containers) while a match
runs; it does not scan or snapshot untouched terrain. Up to 524,288 changed block positions are tracked to bound
memory use. If that limit is reached, further block changes in the selected region are prevented so the tracked terrain
can still be restored. The region is restored after each Search & Destroy round and when any match ends or is stopped.
Players inside the region are moved to the lobby first. The selection is saved with the world. Block writes are
recorded before they occur, including direct writes from modded explosions; check the server log if restoration
reports an error. Failed restores are retried up to three times. It does not recreate destroyed non-block entities
such as paintings or item frames, and does not revert player inventories.

Players can use `/df deploy` (alias `/df tp_team`) to deploy to their assigned team spawn. TDM uses a five-second
respawn cooldown. Objective player deaths preserve inventory, show the KIA screen for five seconds, and return the
player near a controlled sector. Match AI uses faction-specific TaCZ pools: US defenders use western weapons and RU
attackers use Russian-based weapons. RPG-7 and minigun are disabled for normal loadouts and can only be enabled for
Objective mode with `/df weapons destructive true`; the designated Objective anti-armor NPCs still receive RPG-7s.
Disable destructive weapons with `/df weapons destructive false`. They are always blocked in TDM and Search & Destroy.
M320 is excluded from all mod-managed loadouts and remains disabled. Objective mode supports up to 10,000 starting
attacker tickets and 2D capture/recapture zones. Search & Destroy has no respawns during a round, 4-second AI planting, 5-second defusing,
a 75-second bomb fuse with an on-screen countdown, bomb planted/defused alerts, and free-flying KIA spectator mode
between rounds. It runs up to five rounds: each round win resets the S&D round and clears Visceral gore when that
optional mod is installed; after round five, players return to the lobby in Survival mode. Each side fills to the
selected 5v5, 8v8, or 16v16 size with NPCs; round results announce **ATTACKERS WIN** or **ATTACKERS LOSE** with an
audible alert.

Spatial setup commands (`setspawn`, `setobjective pos1/pos2`, `snd setsite`, and `sector pos1/pos2`) can also be run
from command blocks; each uses the command source's position and dimension. Operators can use `/df join attacker
<player>`, `/df join defender <player>`, or `/df deploy <player>` in command blocks to manage a named player.
Eliminated S&D players can freely fly in spectator mode while remaining invisible to other players; they are restored
to Survival and redeployed at the start of the next round. A recovery check restores any non-eliminated player who
is unexpectedly left spectating; eliminated players remain at full health and invulnerable while spectating. The HUD
shows the current round, round wins for each team, and living attacker/defender counts. AI clears and rejects targets
that are eliminated or spectating. Teammates see only their own team's colored name tags
(attackers in red, defenders in blue); these tags are rendered locally and no box outline is drawn. Match AI runs to
objectives at a more restrained speed, attackers can have AI plant even when a human carries the bomb, defenders move
close enough to the planted bomb to defuse it, and S&D AI do not drop loot. Existing bomb/defuse kits are reused
instead of granting another copy; dropped item entities are cleared at the end of S&D rounds only. At the correct site, press the configured
**Plant / Defuse Bomb** key (default **G**) once and wait five seconds for the action to complete.

Match AI sprint faster when urgently flanking, but conserve stamina and recover it while walking; S&D bots reserve
sprints for long, uncontested rotations. Units share combat awareness, flank or hold ambushes, and DMR-equipped units
may seek high ground for long-range fights. Teammates receive throttled faction-specific radio callouts for enemy
sightings, support requests, movement, ambushes, high ground, and wounds; supplied voice lines are mixed with radio
static that fades out as each line finishes.
Squad followers spread into staggered formations in dense foliage and keep wider spacing in open terrain, while
narrow built-up areas use a staggered column. Objective and S&D bots also announce movement to the active sector or
bomb site. An allied unit can
approach a nearby active teammate below 45% health during a match and provide a small heal; when Visceral is installed, it also calls
Visceral's patch-up API reflectively. On round transition and match end, optional Visceral injuries and TaCZ Overhaul
limb health are reset through reflection; neither mod is a required dependency.

Optional health-reset smoke checks:

* With neither optional mod installed, complete a round and check the log for exceptions.
* With Visceral, down/bleed a player and end a round; verify they are healed/upright and client gore is cleared.
* With TaCZ Overhaul, damage player limbs, finish a round, and verify limb health/UI resets without relogging.
* With both mods, confirm no compatibility errors appear in `latest.log`.

Other useful operator commands: `/df end` ends a match, `/df reset` clears match state, and `/df team <team>` or
`/df faction <team> <us|ru|pmc>` changes team/faction assignment.

Sector and bomb-site ground markers show their letter at the world location. Press **J** to hide or show them;
`objectiveBoundaryPreview` in `sem-client.toml` can disable rendering entirely.

### Armor Presets

Presets are bundled in [armor_presets.json](src/main/resources/data/simpleenemymod/armor_presets.json), grouped under
the supported categories `Civilian`, `Military`, and `Police`. Brimm plate items and patches are excluded. Attackers
default to Ratnik and defenders to US armor. Copy the file to `config/simpleenemymod/armor_presets.json` to customize,
then run `/df armor reload`. Missing optional Brimm items are logged and skipped safely.

Use `/df armor list` to print every available set grouped by category, or `/df armor list Military` to print one
category. Operators (permission level 2) select a set with `/df armor <target> <category> <set>`, for example:

* `/df armor attackers Military Ratnik` (attacker default)
* `/df armor defenders Military Us` (defender default)
* `/df armor defenders Military SOBR` (alternate defender kit)
* `/df armor teammate Military Us` (uses the player's assigned team)
* `/df armor enemy Military Ratnik` (uses the opposing team)

Command blocks and the console should use explicit `attackers` or `defenders`; `enemy` and `teammate` require a player
with an assigned team. Outside a match, Russian and American units map to the attacker and defender presets so the
selected kit is applied immediately. Set names can contain spaces because the final argument consumes the rest of the command.

Find the config file here:  
`.minecraft/config/sem-common.toml`

### SuperbWarfare Match Support

SuperbWarfare must be installed for vehicle support. Set a team's vehicle before a match with
`/df configure vehicle attackers <superbwarfare:vehicle_id>` or
`/df configure vehicle defenders <superbwarfare:vehicle_id>`. For example:

* `/df configure vehicle attackers superbwarfare:bmp_2`
* `/df configure vehicle defenders superbwarfare:lav_150`
* `/df configure vehicle attackers default` restores the BMP-2 default; `default` for defenders restores the
  LAV-150.
* Use `/df configure vehicle attackers off` or `/df configure vehicle defenders off` to disable that team's
  vehicles; `default` re-enables its default vehicle.

TDM and Search & Destroy spawn one configured vehicle per team. Objective spawns one LAV-AD anti-air vehicle,
the team's configured ground vehicle, two additional random ground vehicles, and one AH-6 per team. Each
driveable vehicle gets an allied NPC in its first seat to operate it; a nearby regular unit is used when possible,
otherwise a dedicated driver is spawned. Match ticks keep the driver mounted rather than ejecting it under the hull.
Drivers are registered as match AI and are cleaned up with the match. Vehicles receive energy and finite ammo stacks
for their mounted guns, then consume that inventory while firing.

Ground vehicles use hull-sized clearance checks and prefer routes whose surface is tagged
`simpleenemymod:vehicle_roads` (dirt paths, gravel, and cobblestone by default); they seek a clear standoff position
with line of sight and avoid blind reversing when stuck. They follow a configured team route or pursue hostiles;
without either, they stop instead of driving toward a sector or bomb site. Add your map's road blocks to that tag.
On-foot match units yield to an allied ground vehicle while its driver is applying forward input, then resume their
normal combat and objective goals after clearing its path.
Aircraft use their separate flight controller.

***

### Custom Textures

Don't like the soldier skins? That's not a problem! Simple Enemy Mod uses the standard Forge resource path. You can create your own texture pack for the soldiers.

Make sure to follow this folder path in your Zip file: `assets/simpleenemymod/textures/entity/[type of Unit]/texture.png`

**Type of Unit:**

*   `pmc_unit`
*   `ru_unit`
*   `us_unit`

**Texture naming:** `[type of Unit]_variant1.png`

_Examples:_ `pmc_unit_variant3.png` | `ru_unit_variant1.png` | `us_unit_variant2.png`

***

### Custom Weapons

If you want to customize the current weapons of the units, you can use datapacks.

Official datapack templates can be found on my <span style="color:#843fa1"><strong><a href="https://github.com/NekoYuni/SimpleEnemyMod-Datapack-Templates" target="_blank" rel="nofollow">GitHub DataPack Guide</a></strong></span>

***

### **Community Addons**

<span style="color:#3598db"><strong><a href="https://www.curseforge.com/minecraft/mc-mods/simple-enemy-mod-guns-config" target="_blank" rel="nofollow">[TACZ] Simple Enemy: Guns Config</a></strong></span>

<span style="color:#3598db"><strong><a href="https://www.curseforge.com/minecraft/mc-mods/pmc-structures" target="_blank" rel="nofollow">PMC Structures</a></strong></span>

<span style="color:#3598db"><strong><a href="https://www.curseforge.com/minecraft/mc-mods/russian-army-structures" target="_blank" rel="nofollow">Russian Army Structures</a></strong></span>

<span style="color:#3598db"><strong><a href="https://www.curseforge.com/minecraft/mc-mods/us-army-structures" target="_blank" rel="nofollow">US Army Structures</a></strong></span>

<span style="color:#3598db"><strong><a href="https://www.curseforge.com/minecraft/mc-mods/tacz-combined-arms" target="_blank" rel="nofollow">[TaCZ/SBW] Combined Arms</a></strong></span>

***

![image](https://media.forgecdn.net/attachments/description/null/description_e5d8f580-b1a4-472b-a5f0-2cf42096d134.png)

A special thanks to the **TaCZ team** for providing an API that made it possible to bring Simple Enemy Mod to life.

I also want to give a special thanks to **[Default642172](https://www.planetminecraft.com/member/default642172/)**, who authorized me to use their impressive skins in my project.

Big Thanks to **[Aleksandr Iagofarov](https://www.linkedin.com/in/aiagofarov)**  
Volunteer Developer — Tactical AI & Test Infrastructure

Special thanks to **[Berezka](https://www.curseforge.com/members/berezka/projects)** and **[NeoAlive](https://www.curseforge.com/members/neoalive/projects)** for creating community addons for the mod

Finally, I want to thank my small **community** that has always supported me from the beginning and has been very patient.
