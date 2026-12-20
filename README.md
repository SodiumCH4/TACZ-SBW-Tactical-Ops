<div align="center">

# Tactical Ops

[CurseForge Profile](https://www.curseforge.com/members/magnesiumtechyt/projects) · [YouTube Channel](https://www.youtube.com/@MagnesiumTechYT)

![Tactical Ops](https://user79925.na.imgto.link/public/20261220/f4278f090a674e7311c56b6d-untitled.avif)

Tactical Ops is a tactical military-combat derivative of **TaCZ: Simple Enemy**. It builds on the original mod's soldier NPCs, factions, and AI foundation, then expands the experience with multiplayer-style match systems and objective-based game modes.

The project currently includes **Team Deathmatch, Search & Destroy (Plant the Bomb), Objective / Capture the Objective, and Breakthrough**. It is intended to turn Minecraft into a large-scale tactical combat experience.

> [!WARNING]
> **This project is still in beta and is actively being developed.** Features may be incomplete, unstable, or change without notice. Bugs, crashes, unexpected AI behavior, and compatibility problems may occur. **BREAKTHROUGH MODE IS BUGGY AND SHOULD NOT BE USED.** It is currently broken/unstable and may fail during its scripted sequences or prevent a match from completing. Do not select Breakthrough for normal gameplay; use Team Deathmatch, Search & Destroy, or Objective instead. Back up your worlds before testing any beta features.

## Important: Original Mod and Attribution

Tactical Ops is a **derivative, open-source project** based on **[TaCZ: Simple Enemy](https://www.curseforge.com/minecraft/mc-mods/tacz-simple-enemy)**, originally created by **NekoYunii**.

Please support and credit the original creator:

- **Original creator's GitHub:** [NekoYuni](https://github.com/NekoYuni)
- **Original source repository:** [Simple-Enemy-Mod-Public](https://github.com/NekoYuni/Simple-Enemy-Mod-Public)
- **Original CurseForge project:** [TaCZ: Simple Enemy](https://www.curseforge.com/minecraft/mc-mods/tacz-simple-enemy)
- **Original creator's CurseForge profile:** [NekoYunii](https://www.curseforge.com/members/nekoyunii/projects)

This project is independently developed and is **not an official release of, nor affiliated with or endorsed by, NekoYunii**. The original mod's code, systems, and assets remain credited to their respective creators. Please report Tactical Ops-specific issues on this project's page rather than to the original creator.

## My Pages

- **CurseForge projects:** [MagnesiumTechYT](https://www.curseforge.com/members/magnesiumtechyt/projects)
- **YouTube:** [@MagnesiumTechYT](https://www.youtube.com/@MagnesiumTechYT)

## Features

### Soldier factions and AI

- Russian soldiers, American soldiers, and recruitable allied soldiers.
- Long-, medium-, and close-range combat behavior.
- Cover usage, flanking, squad roles, and combat awareness.
- Configurable soldier attributes, accuracy, engagement range, burst behavior, and world spawning.
- Faction-specific weapons and loadouts.

### Recruitable allies and command system

- Recruit PMC allies using a Recruit Table or a spawn egg.
- Open the Commander Menu with **Ctrl + C**.
- Issue commands such as Follow Me, Hold Position, Free Fire, Ceasefire, Attack Target, and formation changes.
- Open an ally's inventory with **Shift + Right-Click**.
- Recruit Table: right-click it with **16 Emeralds** to recruit an allied soldier.

### Match modes

Tactical Ops includes several operator-configured match modes:

- **Team Deathmatch (TDM):** team-versus-team combat with configurable kill limits and respawns.
- **Search & Destroy (S&D / Plant the Bomb):** attackers plant and defend a bomb while defenders attempt to stop or defuse it. There are no respawns during a round.
- **Objective / Capture the Objective:** teams fight to capture and control map sectors. Capturing sectors affects the attackers' ticket count.
- **Breakthrough:** an unfinished multi-stage mode involving air support, helicopter insertion, and a bomb objective. **This mode is currently buggy and is not recommended for use. Avoid selecting it.**

Match setup and operator commands are described below.

## Requirements

| Requirement | Purpose |
|---|---|
| Minecraft Forge **1.20.1** | Required mod loader |
| [TaCZ: Timeless and Classics Zero](https://www.curseforge.com/minecraft/mc-mods/timeless-and-classics-zero) | Required firearm framework and weapon support |
| [Superb Warfare (SBW)](https://www.curseforge.com/minecraft/mc-mods/superb-warfare) | Required for Tactical Ops vehicle support and related vehicle features |
| [Brimm Armors: Tactical Military Armors](https://www.curseforge.com/minecraft/mc-mods/brimm-armors-tactical-military-armors) | Required for the intended armor sets and armor integration |
| Cloth Config (recommended) | Configuration interface support |

Use compatible versions of these mods. The exact required versions may change between releases; check the project's CurseForge files and release notes.

> **These mods are required for the intended Tactical Ops experience.** Install compatible versions of TaCZ, Superb Warfare, and Brimm Armors.
>
> - **TaCZ** provides the firearm framework.
> - **Superb Warfare (SBW)** provides vehicle support.
> - **Brimm Armors** provides the intended military armor content and presets.

## Quick Start

- Recruit a PMC using a Recruit Table or a spawn egg.
- Right-click a spawned recruit to recruit them.
- Press **Ctrl + C** to open the Commander Menu.
- Select allied units and issue orders.
- Press **Shift + Right-Click** on an ally to manage their inventory.

## Match Setup and Commands

Match setup is performed by an operator (permission level 2). Use `/df ui` to open the setup screen.

### 1. Set the lobby and team spawns

Stand at the desired locations and run:

```text
/df setspawn lobby
/df setspawn attacker
/df setspawn defender
```

Optional vehicle spawn locations:

```text
/df setvehiclespawn attackers
/df setvehiclespawn defenders
/df clearvehiclespawn attackers
/df clearvehiclespawn defenders
```

If no custom vehicle spawn is set, vehicles spawn 20 blocks in front of the team's match spawn.

### 2. Select a match mode

```text
/df mode tdm
/df mode objective
/df mode snd
/df mode breakthrough
```

### 3. Configure the selected mode

**Team Deathmatch**

```text
/df mode tdm <killLimit>
```

The kill limit is optional.

**Objective / Capture the Objective**

Create a sector by standing at opposite corners:

```text
/df setobjective pos1
/df setobjective pos2
/df setobjective create <label>
```

Manage sectors:

```text
/df sector list
/df sector remove <name>
```

Configure the NPC count and vehicles:

```text
/df configure objective bots <8|16|24|32>
/df configure vehicles attackers <0-4>
/df configure vehicles defenders <0-4>
/df configure objective <tickets> <allowDestructiveWeapons>
```

The default is four NPC bots per team, with human players counted separately. Ground vehicle counts default to four per team. Objective sectors initially belong to the defenders. Attackers start with 250 tickets by default and gain 70 tickets for each fully captured sector.

**Search & Destroy / Plant the Bomb**

Set the bomb sites:

```text
/df snd setsite A
/df snd setsite B
```

Set the total team size, including players and NPCs:

```text
/df configure snd bots <5|8|16>
```

The default is 5v5. NPCs fill any remaining team slots. S&D has no respawns during a round, AI planting and defusing, a timed bomb, and round-based wins. At a valid bomb site, use the configured **Plant / Defuse Bomb** key (default **G**) and wait for the action to finish.

**Breakthrough (experimental)**

Configure the bomb objective and anti-air area:

```text
/df breakthrough setobjective
/df breakthrough setaa [x y z] [radius]
/df breakthrough setdefenders [x y z] [radius]
```

Optional helicopter spawn and altitude:

```text
/df breakthrough setheli [x y z]
/df breakthrough heliheight <y>
```

Record the jet route:

```text
/df breakthrough jetpath record
/df breakthrough jetpath addpoint [x y z]
/df breakthrough jetpath save
/df breakthrough jetpath show
/df breakthrough jetpath clear
```

Check setup and phase information:

```text
/df breakthrough status
```

Start the match with `/df mode breakthrough` and `/df match start`. The mode currently uses scripted aircraft and helicopter sequences, NPC insertion, and the existing Search & Destroy bomb logic. **WARNING: Breakthrough is currently buggy and should not be used.** Its scripted sequences may fail, behave unpredictably, or prevent the match from completing. This mode is included for testing/development only; choose TDM, S&D, or Objective for normal play.

### 4. Select the arena restoration region

The match can track block changes inside a selected region and restore the terrain when the match ends or an S&D round resets.

Select a square region:

```text
/df restore square 8000 <center>
```

Or select two corners:

```text
/df restore pos1
/df restore pos2
```

Check or clear the selection:

```text
/df restore status
/df restore clear
```

The selected area must contain both team spawns and the active objectives or bomb sites. Keep the lobby outside the restoration region. Only changed blocks are tracked; non-block entities and player inventories are not restored. The system has a finite tracking limit, so use a sensible arena size and keep backups.

### 5. Join and start the match

```text
/df join attacker
/df join defender
/df match start
```

Useful match commands:

```text
/df status
/df match stop
/df end
/df reset
/df deploy
/df tp_team
```

Other team and faction management commands:

```text
/df team <team>
/df faction <team> <us|ru|pmc>
```

## Vehicle Support

**SuperbWarfare is required for vehicle support.** Match vehicles can be configured per team:

```text
/df configure vehicle attackers <superbwarfare:vehicle_id>
/df configure vehicle defenders <superbwarfare:vehicle_id>
```

Examples:

```text
/df configure vehicle attackers superbwarfare:bmp_2
/df configure vehicle defenders superbwarfare:lav_150
```

Use `default` to restore a team's default vehicle, or `off` to disable that team's vehicles:

```text
/df configure vehicle attackers default
/df configure vehicle defenders off
```

Vehicle availability and behavior depend on the installed SuperbWarfare version and the selected match mode. Some advanced aircraft or insertion features may also use additional vehicle integrations. Check the release notes for current compatibility.

### Custom ground-vehicle routes

Operators can record named routes for tracked and wheeled vehicles:

```text
/df vehiclepath start attackers path1
/df vehiclepath stop
/df vehiclepath list attackers
/df vehiclepath remove attackers path1
```

Use `defenders` instead of `attackers` to manage the defender team's routes. Start recording at the route's beginning, travel along the intended path, and stop to save it. Routes are stored with the world and dimension.

## Armor Presets

**Brimm's Armor is required for the intended Brimm armor integration and armor presets.**

Presets are stored in:

```text
src/main/resources/data/simpleenemymod/armor_presets.json
```

Copy the file to `config/simpleenemymod/armor_presets.json` to customize it, then reload:

```text
/df armor reload
```

List available presets:

```text
/df armor list
/df armor list Military
```

Apply a preset (operator permission level 2):

```text
/df armor <target> <category> <set>
```

Examples:

```text
/df armor attackers Military Ratnik
/df armor defenders Military Us
/df armor defenders Military SOBR
/df armor teammate Military Us
/df armor enemy Military Ratnik
```

Presets are grouped into `Civilian`, `Military`, and `Police`. Missing optional armor items may be skipped, depending on the installed content.

## Configuration

The common configuration file is located at:

```text
.minecraft/config/sem-common.toml
```

Depending on the version, configuration options include:

- Basic entity attributes
- Engagement and render distance
- Soldier accuracy
- Shots per burst and cooldowns
- World spawn probabilities

Client-side objective marker rendering can be adjusted in `sem-client.toml`. The **J** key toggles sector and bomb-site markers in supported builds.

## Customization

### Custom soldier textures

Tactical Ops uses the standard Forge resource-pack path. Place textures in:

```text
assets/simpleenemymod/textures/entity/<unit_type>/texture.png
```

Supported unit types include:

- `pmc_unit`
- `ru_unit`
- `us_unit`

Texture names use the unit type and variant, for example:

```text
pmc_unit_variant3.png
ru_unit_variant1.png
us_unit_variant2.png
```

### Custom weapons

NPC weapon pools can be customized with datapacks. The original project also provides datapack templates in its [GitHub repository](https://github.com/NekoYuni/SimpleEnemyMod-Datapack-Templates).

## Credits

Tactical Ops is built upon the work of the original **TaCZ: Simple Enemy** project.

- **NekoYunii** — original creator of TaCZ: Simple Enemy and its original systems.
- **TaCZ Team** — firearm framework and API.
- **Default642172** — soldier skins, used with permission in the original project.
- **Aleksandr Iagofarov** — Tactical AI and test infrastructure contributions to the original project.
- **Berezka** and **NeoAlive** — community addons and contributions to the original mod.

Please refer to the original project for its full credits and licensing information: [TaCZ: Simple Enemy on CurseForge](https://www.curseforge.com/minecraft/mc-mods/tacz-simple-enemy).

---

**Tactical Ops is an independent community derivative.** It is not the original TaCZ: Simple Enemy project. All original work remains credited to its respective creators.
