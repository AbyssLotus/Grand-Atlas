# Commands

Every Grand Atlas command needs operator rights (permission level 2). Names tab-complete. Results with
coordinates are clickable: click to put a `/tp` to them in the chat box.

They are all run and checked by the `commandCheck` dev run (`gradlew :mc1211:runCommandCheck`, debug/CommandCheck):
every command, and every name each `locate` offers, from spawn. The report goes to
`mc1211/run-commands/grandatlas/command_check.txt`.

## Where am I

| Command | What it says |
|---|---|
| `/grandatlas where` | What you stand in, largest scale first (landform, macro, site, feature), the height breakdown, the biome, the nearest water |
| `/grandatlas seed` | The core seed Grand Atlas works from (not the world seed: it is derived from it) |

## Finding things

`/grandatlas locate <name>` finds the nearest of a kind from where you stand:

| Kind | Names |
|---|---|
| Landforms (province centres, within ~450 blocks) | `lowlands`, `hills`, `highlands`, `megarange`, `misty_peaks`, `canyon_plateau`, `rock_desert`, `dune_sea`, `playa`, `volcanic_wastes`, `rift_valley`, `karst`... (every landform tab-completes) |
| Macros (centre and size) | `great_plateau`, `massif`, `basin`, `crater`, `elevated_mesa`, `fault_block`, `great_sinkhole`, `shattered_plateau`, `sundered_land`, `sky_pillar`, `spire_crown`, `coiled_peak`, `horn`, `monolith`, `tepui`... |
| Composites | `composite` (any macro with a guest on it), `composite_<guest>`: `composite_sky_pillar`, `composite_spire_crown`, `composite_coiled_peak`, `composite_horn`, `composite_monolith` |
| **Plateau edge** | `plateau_edge`: the nearest point of the nearest Great Plateau's rim, a spot on the cliff top, with the drop to its foot |
| **Plateau waterfall** | `plateau_waterfall`: the nearest water pouring off a Great Plateau's rim (the water at the brink and the drop), searching the nearest six plateaus |
| **Twin peaks** | `twin_peaks`: the nearest split mountain, on the path through its cleft at the middle (searched out to ~25 km; their own grid, so they may stand over another meso site) |
| Meso sites (centre, size, what's in it) | `pond_country`, `sinkhole_field`, `hoodoo_garden`, `cinder_field`, `glade`, `butte_field`, `tor_hills`, `tarn_basin`, `erratic_field`, `lake_district`, `terrace_falls`, `spotted_lake`... |
| Island seas | `archipelago`, `atoll_field`, `volcanic_chain` |
| Rock formations and trees | `god_tree`, `rock_arch`, `spires`, `pillar_mountains`, `rock_fins`, `spike_field`, `stone_ring`, `outcrop` |
| Wonders | `the_hollow`, `great_geode`, `titans_grave`, `titan_skull`, `aurora_vault`, `aurora_well`, `worldroot`, `sky_isles` |
| Underground | `karst`, `swallet`, `worm_bore`, `mega_cavern`, `underground_sea`, `rift`, `great_rift` (says whether it opens to the sky at its middle), `cave_mouth`, `cenote`, `spiral_gallery`, `chalk_caves`, `clay_caves`, `soil_caves`, `great_hall`, `colossus`, `expedition`, `fungal_grove`, `root_cathedral` |

## Tools

| Command | |
|---|---|
| `/grandatlas show <caves\|water\|provinces\|off>` | Draws a debug overlay round you (needs a player) |
| `/grandatlas survey caves` | A few minutes' survey of the caves round you; results in chat and `grandatlas/cave_survey.txt` |
| `/grandatlas mobcheck <biome> <category> <x> <z>` | Runs the natural spawner's checks in the nearest such Grand Atlas biome, no player needed |
| `/grandatlas watertest` | Builds a water test rig where you stand (it changes the world) |
| `/grandatlas domus` | Into Domus Mortus and back (not in this build: it comes in 1.2) |
