# Regions: the Grand Atlas plan (draft for the user's approval, 2026-12-03)

Answers `G:\SeaWeed League\floorbound\docs\GA_REGIONS_SPEC.md` (requirement ids REG-n are that sheet's).
mc1211 only. Approved by the user 2026-12-03 ("Approve, start R1"); the three questions in §7 were left
open, so the suggestions stand for now (regions as 1.2.0, opt-in, Lake District / Tarn Basin / Caldera).

**Status:** R1 built 2026-12-03 on the `regions` branch; reference and results in docs/REGIONS.md.
R2 not started (needs the user's look at R1 first).

## The shape of it

A **region map** sorts a dimension's land into a tree of named areas. Each area is an instance of a
**region type** (a datapack file) that says what land it wants, how it shapes the ground (**carvers**),
what it dresses it with (**details**), what biome it paints, which child regions it holds, and which
**sockets** (anchor points) it exposes. Grand Atlas shapes and reserves; Floorbound builds gameplay.

Regions are **off unless a dimension's config turns them on** (the floor config's `regions` block), so
every existing world keeps its exact terrain (REG-40; proved with the runGenBench fingerprint).

## 1. Data (REG-30)

Three datapack registries, loaded with the world like dimensions (NeoForge
`DataPackRegistryEvent.NewRegistry`), so they exist before the terrain core is built:

| Registry | Folder | What one file is |
|---|---|---|
| `grandatlas:region` | `data/<ns>/grandatlas/region/*.json` | A region type |
| `grandatlas:region_carver` | `data/<ns>/grandatlas/region_carver/*.json` | A carver tuning: a code carver type + its numbers |
| `grandatlas:region_detail` | `data/<ns>/grandatlas/region_detail/*.json` | A detail pool |

A region type (fields as in the spec's example, settled here):

```json
{
  "size": [120, 240],                        // footprint length range, blocks
  "aspect": [0.35, 0.6],                     // width / length
  "land": { "biomes": ["#minecraft:is_badlands", "minecraft:savanna"], "min_height": 70,
            "max_height": 400, "water": "avoid", "slope": [0, 0.8] },
  "overlap": "none",                         // none | children | any
  "biome": { "set": "minecraft:badlands", "where": "footprint" },   // or "carved", or omitted
  "carvers": { "count": [1, 2], "pool": [ { "carver": "floorbound:canyon_trench", "weight": 3 } ] },
  "lining": { "walls": "auto", "floor": "auto" },  // auto = from the biome (terracotta in badlands, stone in forest)
  "details": ["floorbound:dry_surface"],
  "children": [ { "region": "floorbound:cave", "count": [1, 1] }, { "region": "floorbound:small_inlet", "chance": 0.5 } ],
  "sockets": [ { "name": "dungeon_entrance", "on": "cave_wall", "count": 1 } ],
  "reserve": false                           // true: socket-only region (REG-34): reserves space, carves nothing
}
```

The floor config gains `regions` (REG-31), exactly as in the spec: `guaranteed`, `fill`, `density`,
plus `max_depth` (default 4) and `spacing` (default 48 blocks between sibling regions).

## 2. The region map (REG-1 to REG-7)

- **Built once per dimension** for a floor (REG-41), when its terrain core is built, from the world seed,
  the floor salt and the config only. Same inputs, same map, on every machine (REG-1).
- **Placement, in order:**
  1. *Candidates:* the core's plan (the land before rivers) sampled on a 16-block grid over the disc:
     biome kind, height, slope, distance to water, distance to rim and pads.
  2. *Guarantees* (REG-2): placed first, largest first. Each takes the best-scoring spot for its `land`
     rules that keeps its spacing, stays off pads and inside the lip (REG-5, the floor API's
     `Floor.holds` test). No spot fits: the closest fit (the log says which rule it broke).
  3. *Fill* (REG-3): weighted picks into the remaining land until the covered share reaches `density`.
  4. *Children* (REG-4): each region places its children inside its own footprint, recursively, to
     `max_depth`. A child's `land` is judged on its parent's shaped ground, so a cave goes in a canyon wall.
- **Footprints** are rotated ellipses with a wobbled edge (never a drawn circle), kept in a coarse grid
  index, so "which regions hold this block" is a handful of tests (REG-32, cheap enough for mob spawns).
- **Endless worlds** (REG-7): the same placer per 1024-block cell, with fill only (no guarantees),
  cached like the meso sites. Phase R4.

## 3. Shaping the land (REG-10 to REG-13)

Carver **types** are code; tunings are data (REG-11). Two families:

| Family | Where it runs | Types in the first set |
|---|---|---|
| **Ground carvers** (height of the land) | In the terrain core, **before** the river network routes, so rivers, lakes, the lip and the floor guard see a canyon as real ground (REG-10) | `trench` (winding canyon/ravine, terraced or sheer walls), `basin` (an inlet or bowl: "sphere + chaos" as ground), `stepped_pyramid` (offset/stepped mound or mesa, cut or fill), `spires` (hoodoo/spire field) |
| **Volume carvers** (3D, under or into the ground) | In the cave pass, with Grand Atlas's own caves | `blob` ("sphere + chaos" chamber), `worm` (winding tunnel), `arch` (natural arch over a gap) |

- Each carver can **cut**, **fill** or **line** (REG-12). Lining paints walls and floors from the
  region's `lining`, or from the biome when `auto` (badlands: terracotta bands; forest: stone and moss;
  snow: packed ice and stone).
- **Biome painting** (REG-13): a region may set the biome over its footprint or only over what it
  carved, with a ragged edge, through the biome source.
- Rivers that reach a carved wall: the routing sees the carved ground, so a river enters a canyon at its
  head and runs its floor, or goes round a raised mound. Acceptance 4 checks no river ends in a wall.
- Grand Atlas's quality rules apply to every carver (REG-42): Rule of Cool, composed and dramatic,
  existing blocks only, floating water minimal.

## 4. Dressing (REG-20, REG-21)

One feature, `grandatlas:region_detail`, at the vegetation step: for each chunk it asks the region map
which regions touch it, and runs their detail pools. A detail entry:

```json
{ "feature": "minecraft:patch_dead_bush", "placement": "surface", "count": [2, 5],
  "when": { "biomes": ["#c:is_dry"], "parent": ["floorbound:dry_region"], "depth": [0, 30] } }
```

Placements: `surface`, `cave_floor`, `wall`, `ceiling`, `water_edge`. A detail can be a configured
feature (vanilla, Grand Atlas or another mod's) or a structure template (`template: "ns:path"`).
`parent` reads the whole chain, so "vines only in a ravine under a forest" works (REG-21).

## 5. API, sockets and commands (REG-32 to REG-36)

New in `com.seaweed.grandatlas.api` (the stable package):

```java
List<RegionInfo> GrandAtlasRegions.chainAt(ServerLevel level, int x, int y, int z); // innermost first
List<RegionInfo> GrandAtlasRegions.all(ServerLevel level);
List<Socket> GrandAtlasRegions.sockets(ServerLevel level, String name);              // e.g. "dungeon_entrance"
Optional<RegionInfo> GrandAtlasRegions.nearest(ServerLevel level, ResourceLocation type, BlockPos from);
// RegionInfo: id, type, depth, parent id, bounds, centre, stable name seed. Socket: name, pos, facing, region id.
```

- **Sockets** (REG-33): resolved on the shaped ground: `cave_wall` picks a wall point of the region's
  cave carver, `surface` a level spot, `center` the middle. Grand Atlas clears and reserves a little
  space at each (no trees, structures or Grand Atlas features inside).
- **Socket-only and pad regions** (REG-34): `reserve: true` carves nothing; a region may name a floor
  pad (`"on_pad": 0`) to sit on it.
- **Commands** (REG-35, REG-36): `/grandatlas region here`, `/grandatlas region map` (a top-down PNG
  of the map coloured by type, in the world folder), `/grandatlas region locate <type>`.

## 6. Phases

Each phase ends with its own checks and screenshots, and the user's look before the next starts.

| Phase | What lands | Proves |
|---|---|---|
| **R1: map and API** | Registries, region map, guarantees/fill/children, footprints, sockets on flat ground, socket-only regions, API, commands, PNG. **No terrain change yet.** | Acceptance 1–3 (same seed, same PNG; every guarantee placed over 200 seeds; nothing on pads or past the lip). Floorbound can start using chains, names and socket-only regions. |
| **R2: ground carvers** | trench, basin, stepped_pyramid, spires; lining; biome painting; rivers routed over carved ground. | Acceptance 4–6 (rivers never end in a wall; a canyon reads as land in screenshots; default fingerprint unchanged; CPU per chunk in budget). |
| **R3: volume carvers and details** | blob, worm, arch; `cave_wall` sockets; the detail feature and pools. | Acceptance 7 with Floorbound (a field dungeon at a `dungeon_entrance` socket). |
| **R4: later** | Endless-world regions (REG-7); first meso sites as region types (REG-14); a theme flag to drop vanilla ores on a floor (REG-37). | Fingerprint unchanged for worlds without regions. |

Test tools: a `regionCheck` self-check (map determinism, guarantee sweep, pad/lip clearance), the
existing runFloorCheck and runFloorLook extended with region views, runGenBench for speed and the
default fingerprint.

## 7. Questions for the user

1. **Version.** 1.2 is planned as Domus Mortus. Regions are the bigger change and Floorbound needs them
   first. Suggested: regions ship as **1.2.0**, Domus Mortus moves to **1.3.0**. (Or regions in 1.2
   alongside Domus, or Domus first.)
2. **Ordinary worlds.** Regions on by default in non-floor worlds later (R4), or always opt-in? Suggested:
   opt-in until it has been seen in game, then decide.
3. **First meso sites to become region types** (R4). Suggested: Lake District, Tarn Basin and Caldera
   (already "areas with children"); the rest stay as they are.
