# Grand Atlas 1.1.1 — update log

For Minecraft 1.21.1, NeoForge 21.1.197 or newer. Jar: `grandatlas-1.1.1+mc1.21.1.jar`.

**Use a new world.** The terrain changed (twin peaks added, climate themes gone), so chunks generated
by 1.1.1 won't line up with chunks an older version already made.

**Vanilla Backport 1.2.2 or newer (with its library Platform) is now required.**

## Highlights

- **Twin peaks.** A new landmark mountain: about 370 blocks tall and a kilometre across, split at the
  summit by a jagged, overhanging cleft that runs down to a path through its foot. Rock faces in layers
  with narrow walkable ledges at matching heights on both sides, undercuts beneath each ledge, bare rock
  and meadow, low rocky hills either side. The cleft opens toward the low ground, so you walk in from the
  open side. About one every 8 km on inland lowland and hill country, and it can rise right over other
  terrain features (a lake district round its foot, crag towers on its hills).
  `/grandatlas locate twin_peaks`.
- **Yappling villages.** Walled sandstone and sulfur-brick towns round a giant bell, mostly in jungles,
  sometimes in savannas and deserts: one to four walled wards with gates, winding roads, homes, shops, map
  makers, farms, a hospital, a smith and a tower, fresh loot in chests, barrels and shelves.
  `/locate structure grandatlas:yappling_village`.
- **The deep's darkness works with shaders.** Below y -64 unlit rock fades to pitch black (fully by
  y -110) with any Iris shader pack, as it does without one. Torches, lava, glowing blocks and dynamic
  lights still light things up. Where the sky reaches down (the foot of a great rift open to the sky) it
  stays daylit, and the black fog fades there too.
- **Faster world generation:** about 40% less CPU per chunk (2.8 to 5.1 chunks a second in the
  benchmark).
- **No more freezes after long teleports:** a new area's caves are ready in about 6 seconds instead of
  25-40, and chunk loading no longer stalls the server.

## Removed

- **Regions, themes and realms** (campsites, fairy circles, oases; Frostlands, Sand Sea, Emerald
  Tropics; Crownlands and the other realms), with their commands, data types, config switch and API.
  The twin peaks were the piece worth keeping and are now ordinary terrain.

## Changes

- **Great rifts** (kilometre-long chasms 250-450 deep, crossed by stone bridges) are three times as
  common; on land about one opens to the sky in every 7 km square.
- **Spire districts** are fewer and sparser (about a fifth as many spires).
- **Pillar mountains** (Zhangjiajie-style towers) are 7% as common; they crowded each other and
  structures.
- **Rivers in the cold** stay open: only still water (lakes, pools) freezes.
- **Sea and shore structures** (shipwrecks, ocean ruins, pirate villages...) need open water and an even
  seabed, or gentle ground on the shore, so none is built up a fjord wall or a sea cliff.
- The H2CO3 pack's birch trees no longer carry diorite and andesite.
- New locates: `plateau_edge` (a spot on a Great Plateau's cliff top) and `plateau_waterfall` (a waterfall
  pouring off one). `locate rift` / `great_rift` say whether the rift opens to the sky. Every command was
  checked; see docs/COMMANDS.md.

## Fixes

- In packs where another mod injects biomes through Lithostitched (Thaumaturge does), the Biomes O'
  Plenty / BWG biome blend was silently off. Fixed.
- No more sheer walls, up to 300 blocks tall, where a high stream's bank met a fjord or a deeper river;
  no more lone pillars standing in rivers and pond country.
- River bank guards no longer step at waterfalls; fjord walls on very tall land no longer stop in a step;
  river valleys no longer stop short on one side.
- Rock formations and god trees no longer overlap each other, set pieces or other features, and trees no
  longer stand inside rock.
- Floating rock is cleared wherever the ground is shaped in 3D, including across chunk borders.
- The Rock Desert's slot canyons no longer have one-block shafts 100 blocks deep.

## Checked before release

- Core self-check: all sections pass.
- Command check: all 102 commands answer.
- Benchmark: 625 chunks, 0 failed, 265 ms of CPU a chunk.
- Shader darkness: tested with Iris 1.8.14 and Lumina Event Horizon (unlit room, torch, lava, a shaft
  open to the sky), and with shaders off.
- The release jar has no Domus Mortus data (it ships in 1.2).
