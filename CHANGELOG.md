# Changelog

## 1.2.0 (in progress) — regions: small places worth finding

- **Regions:** the world is now dressed with small places to find, each fitted to its biome and built from
  vanilla blocks: old campsites (a fire ring with log seats), woodcutter's clearings, fallen
  giants, fairy circles, berry thickets, boulder scree, bone yards, overgrown ruins, beehive groves and
  flower meadows. Trees keep out of their clearings, crowns included, and so do rock formations.
- On by default for new chunks; `[regions] enabled = false` in `config/grandatlas-common.toml` turns them
  off (worlds then generate exactly as in 1.1.0).
- Datapacks and other mods can add their own region types (`data/<ns>/grandatlas/region/`), and query
  regions through `com.seaweed.grandatlas.api.GrandAtlasRegions` (docs/REGIONS.md).
- `/grandatlas region here | list | map | locate <type>`.
- **Themes:** large areas, 3 to 6 km across, where the whole land leans one way: the **Frostlands**
  (snowfields, snowy taiga, ice spike fields, frozen ponds, igloos with a camp outside), the **Sand Sea**
  (desert and badlands, oases with palms, half-buried sandstone ruins, caravan camps) and the **Emerald
  Tropics** (jungle and bamboo, waterfall grottoes, irregular bamboo groves, overgrown stepped shrines).
  Themes settle where the climate already leans their way and strengthen it, fading out at their edges;
  about a quarter to a third of the land lies in one. Datapacks can add themes
  (`data/<ns>/grandatlas/theme/`, docs/THEMES.md). `/grandatlas theme here | list | locate <theme>`.
- **Realms** (in progress): storybook lands with parts they always have on a floor plan. The **Crownlands**
  (a castle on a crowned hill at the heart, a great plateau due south, snow mountains, a desert, a
  volcano, misty needle country, a hidden valley, the Sundered Pair, a lake and tropics round it), the
  **Ashen Reach** (a jagged mountain ring with one gate and a spire), the **Glass Waste** (a dune sea with
  a salt pan and refuge mesas) and the **Fey Hollow** (a court mound, a pool, barrows). Realms never touch,
  rivers still find the sea through them, and datapacks can add their own (`data/<ns>/grandatlas/realm/`).
  `/grandatlas realm here | list | locate <realm>`.
- Sculpts (core/Sculpt): 3D carves over the heightmap for overhangs; the twin peaks are now one mountain split by a jagged, overhanging cleft, with strata ledges and bare rock.
- The H2CO3 pack's birch trees no longer carry diorite and andesite (birch wood instead).
- Realm lakes fill: half their part across with a natural shoreline, no longer refused by the river network (fjords, rivers crossing the bowl, a dip at the bowl's edge). Realm marshes have pools.
- Pillar mountains (the Zhangjiajie-style rock towers) are 7% as common: they crowded each other and structures.
- Only still water freezes in the cold (lakes, pools): running rivers in snowy country stay open, where all of them were iced over.
- Sea and shore structures (shipwrecks, ocean ruins, pirate villages...) are judged too: one at sea needs open water over its whole footprint and an even seabed, so none is built up a fjord wall or a sea cliff; one on the shore needs gentle ground.
- Terrain sweep fixes (docs/TERRAIN_SWEEP_2026-12-08.md):
  - No more sheer walls, up to 300 blocks, where a high stream's protected bank met a fjord or a deeper river. A bank now rises from the lower water at a steep slope instead. The lone pillars standing in rivers and pond country are gone too.
  - Bank guards no longer step at waterfalls and fall faces, which drew walls across hillsides.
  - Fjord walls on very tall land no longer stop in a step: they lean back less and always end inside the reach the river carve searches. River valleys no longer stop short on the side their skew draws out.
  - Rock formations and god trees no longer overlap each other: landmarks claim their ground first, then the big formations, then the small. None is built into a set piece or a meso site, and trees no longer stand inside rock.
  - Floating rock is cleared wherever the ground is shaped in 3D (Megarange slopes, wind-carved rock, clefts), not only in crag country, including pieces that cross a chunk border.
  - The Rock Desert's slot canyon walls are no longer carved into one-block shafts 100 blocks deep.

## 1.1.0 — more rivers, faster world generation

- **More rivers:** about twice as much river water on land. Streams start from smaller catchments, and
  dry country and small islands get their own streams instead of almost none. Fjords still form only on
  sizeable rivers, so cold coasts don't turn into a comb of them.
- **Rivers:** fewer gorges where a river crosses flat ground (from 41% of the course to about 5%).
  Creek banks are grass and dirt instead of grey gravel walls, and small creeks no longer sit in a deep
  ditch: bank height now scales with the river's size.
- **Fix:** structures on slopes now blend into the ground. Minecraft's terrain adaptation (ground built
  up under a structure, slopes cut away above it) was about a quarter as strong in Grand Atlas worlds,
  so buildings such as IDAS's Haunted Manor stood on bare foundations over the drop.
- **Fix:** beside some free-falling waterfalls a few columns had no ground height at all, which could leave
  a hole or a broken column in the terrain.
- **Fix:** a rare crash during world generation (a ConcurrentModificationException in the cave system)
  when several threads generated chunks at once, which could also leave a chunk missing a few caves.
- **Performance:** world generation uses about **36% less CPU per chunk**. The cave system now keeps the
  work it has done for each column of a chunk instead of redoing it almost every block, and two of the
  world's base fields are remembered instead of recalculated.
- **Existing worlds:** rivers changed, so newly generated chunks next to old ones can show a seam where a
  river or valley meets terrain made by an earlier version.
- Tip: run **C2ME** alongside Grand Atlas. Without it, Minecraft's own chunk scheduler leaves most of
  the CPU idle while generating.

## 1.0.1 — lower memory on servers and many-core machines

- **Performance:** the set pieces' site cache (Hollows, Geodes, Titan's Graves, Aurora Vaults, the
  Worldroot, the Hanging Mountains) is now shared by every worldgen thread and capped, instead of a copy
  of up to 20,000 sites per thread. With C2ME and Distant Horizons generating on many threads, that copy
  held about 120 MB in Create Atlas; memory use no longer grows with the core count. The world generates
  exactly as before: same seed, same set pieces.

## 1.0.0 — first public release (Minecraft 1.21.1, NeoForge)

The first release on Modrinth. Grand Atlas replaces the Overworld's terrain and biome placement.

New since the 0.13 test builds:

- **Ten new macro landforms:** great craters, monoliths, fault blocks, shattered plateaus, great
  sinkholes and titan horns, plus four fantasy ones: Spire Crowns, Coiled Peaks, Sundered Lands and Sky
  Pillars. Some hosts carry a second landform on their ground, such as a spire standing on a plateau.
- **Biome mods:** Biomes O' Plenty, Oh The Biomes We've Gone and other TerraBlender biome mods now place
  their biomes on Grand Atlas's land, with their own surfaces and trees. How much land they get is set
  in `config/grandatlas-common.toml` (`biomeMods.weight`, default 0.6; 0 turns them off).
- **Structure mods:** surface structures no longer generate on steep slopes, in rivers or against
  cliffs. Grand Atlas's biomes are added to the common biome tags, so more mods' structures find them.
- **Climate:** deserts, badlands, swamps, snowy plains and plains are more common; forests still lead.
- **Rivers:** streams join where they meet instead of running side by side, and wander gently instead of
  zigzagging. Rock formations no longer float or leave walls of grass under them.
- **Two creatures:** the Potted Monster, a snapping plant in a pot that passes for a houseplant among
  the giant mushrooms of the fungal forests, and the Crystal Eel of the Aurora Vaults.
- **Performance:** much lower memory use in large modpacks (the cave caches are shared and capped).

Also in 1.0.0:

- **Landforms:** megaranges up to y 1024, canyon plateaus, dune seas, rock deserts, salt playas;
  great plateaus, massifs, basins and elevated mesas several kilometres across.
- **Water:** a real drainage network with rivers that reach the sea, waterfalls, lake districts,
  calderas, fjords and island seas; river water with a current; no floating water.
- **Underground to y -512:** cave networks, worm bores, mega-caverns and rifts, underground lakes and
  seas, eight new cave biomes, and set pieces (Aurora Vaults, the Worldroot, the Hollow, Great Geodes,
  Titan's Graves, the Hanging Mountains).
- **Real-world wonders:** tepuis with falls off their rims, rift valleys, rainbow mountains, spotted lakes.
- **High fantasy:** the Misty Peaks, the Volcanic Wastes, the Silverwood, Glimmer Vales, the Sky Isles,
  and fantasy sites (crystal gardens, standing stones, floating rocks, bone fields, petrified forests).
- **The Grand Atlas guide book:** pages that fill in as you explore, 3D models of each place, the
  coordinates of everything you've found, and ripped maps in chests that point the way.
- Named places, a chosen spawn, villages by the water, every vanilla forest biome, and thousands of
  hand-built trees and rock formations from community packs (see Credits).

Needs a new world. Optional: Vanilla Backport for the newer blocks and biomes.
