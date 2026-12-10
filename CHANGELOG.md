# Changelog

## 1.1.2 — Other mods' structures in Grand Atlas biomes

- **Structures from other mods now spawn in Grand Atlas's own biomes.** Each of our biomes stands in for a
  vanilla one, for structures only: Silverwood and Cloud Forest as forest, Glimmer Vale as meadow and
  flower forest, red desert as desert and badlands, salt flats as desert, Rainbow Mountains as badlands,
  Misty Peaks as stony peaks, tepui summits as meadow, salt marsh as swamp, pebble beaches as stony shore,
  our rivers as river, the sky isles' gardens as meadow, root caves, glowworm grottos, fungal forests, the
  Aurora Vault, the Hollow and the Worldroot's hall as lush caves, and the other caves as dripstone caves.
  Only the structures' own biome lists widen; biome tags are untouched, so other mods' trees, ores and mobs
  stay out. Titan's Grave, the Hanging Peaks, volcanoes, the Volcanic Wastes, crater lakes and the Spotted
  Lake get none added, and the wonders' guarded parts stay clear as before. In the World of Wonder pack, 115
  structures gained biomes and about 12% more structures are built (IDAS's underground camps half as many
  again, its ancient portals and nexus 60% more; Fisherman's Lodge, which only takes rivers, can spawn at all).
- The ground check treats our rivers as rivers (`c:is_river`), so river structures aren't turned away at the water.

## 1.1.1 — Yappling villages, twin peaks, darkness under shaders

- **Regions, themes and realms are gone.** The small regions (campsites, fairy circles, oases...), the
  climate themes (Frostlands, Sand Sea, Emerald Tropics) and the storybook realms (Crownlands and the rest)
  were taken out, with their commands, data types and API. Their best piece stays as ordinary terrain:
- **Twin peaks:** a new meso site. One mountain, about 370 blocks tall and a kilometre across, split at its
  summit by a jagged, overhanging cleft that runs down to a path through its foot; steep rock faces in
  strata with narrow walkable ledges at the same heights on both sides, undercuts under each ledge, bare
  rock and meadow instead of forest, and low rocky hills either side. The cleft faces the lowest ground
  round it, so the way in comes from the open side. About one every 60-80 km2 on inland lowland and
  hill country; on a grid of its own, so it can rise over another meso site (a lake district or pond
  country round its foot, crag towers on its hills). `/grandatlas locate twin_peaks`.
- **The deep's darkness now works with shader packs.** Below y -64 unlit rock fades to black (fully by
  y -110) with any Iris pack on, as it does without one; torchlight, lava and glowing blocks still show.
  The old fix only turned down a brightness value none of the tested packs read. Where the sky reaches
  down (the foot of a great rift open to the sky) it stays daylit, with shaders or without, and the
  black fog fades out there too.
- **Faster world generation:** about 40% less CPU per chunk (438 to 265 ms in the 625-chunk benchmark,
  2.8 to 5.1 chunks a second), mostly from dropping the realm and theme lookups.
- Sculpts (core/Sculpt): 3D carves over the heightmap for real overhangs; the twin peaks are the first shape that uses them.
- **Yappling villages:** walled towns of sandstone and sulfur brick round a giant bell, mostly in jungles,
  sometimes in savannas and deserts. Each town is a bell ward with one to three smaller wards leaning on it
  (L-, T- or cross-shaped), walled off from each other with gates between, a main gate on the bell's door
  side and sometimes a second. Roads bend from every gate into the town; homes, shops, map makers, farms, a
  hospital, a smith and a tower stand along them. The land inside the walls is levelled (within 3 blocks)
  and eases into the country round; chests, barrels and shelves roll fresh loot; the bell's path lamps
  shine. Trees, bamboo and boulders keep out. `/locate structure grandatlas:yappling_village`.
- **No more freezes after long teleports:** reaching new ground no longer stalls chunk loading and the
  server. Every worldgen thread (chunk workers, Distant Horizons) now shares one copy of each cave cell,
  mega-cavern and set piece instead of each building its own, set pieces that can't reach a spot are
  skipped without being worked out, and the cave cache drops its oldest cells instead of clearing.
  A new area's caves are ready in about 6 s instead of 25-40 s. The world generates exactly as before.
- **Vanilla Backport is now required** on 1.21.1 (1.2.2 or newer, with its library Platform): the biomes
  and the new structures use its blocks.
- The H2CO3 pack's birch trees no longer carry diorite and andesite (birch wood instead).
- Pillar mountains (the Zhangjiajie-style rock towers) are 7% as common: they crowded each other and structures.
- **Fixed:** in packs where another mod injects biomes through Lithostitched (Thaumaturge does), Grand Atlas's biome source is wrapped, and Grand Atlas no longer recognised it: the blend of Biomes O' Plenty / BWG biomes was silently off. It now looks through the wrapper.
- `/grandatlas locate plateau_edge` finds the nearest Great Plateau's rim (a spot on the cliff top, with the drop below), and `plateau_waterfall` the nearest waterfall pouring off one.
- Commands checked one by one (docs/COMMANDS.md, a new reference): `locate composite_<kind>` offers only kinds that can stand on another; `locate rift` and `great_rift` say whether the rift opens to the sky; `locate` no longer offers the retired Hanging Mountains, and the wonders are searched out to about 30 km.
- Great rifts (the kilometre-long chasms 250-450 deep, crossed by stone bridges) are three times as common: one rift in four is great, not one in twelve. On land, about one opens to the sky in every 7 km square (it was one in every 12); every great rift of before is still there.
- Spire districts are fewer and sparser: on 8% of land instead of 15%, with a spire in about 15% of their cells instead of 36% (about a fifth as many spires in all).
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
