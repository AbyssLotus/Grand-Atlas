# Regions (1.21.1): reference

A **region map** sorts a floor's land into a tree of named areas: guaranteed regions first, a weighted
fill after, and children inside their parents. Grand Atlas places them and exposes them through an
API; Floorbound (or any mod) builds gameplay on them. The design and the phases are in
docs/REGIONS_PLAN.md; the request is Floorbound's docs/GA_REGIONS_SPEC.md (requirement ids REG-n).

**Phase R1 (this):** the map, guarantees, fill, children, sockets, the API, commands and a PNG.
**Regions do not change the terrain yet**: carvers come in R2 (ground) and R3 (under the ground), with
details and cave-wall sockets. Region type files may already carry those fields; R1 ignores them.

Regions are off unless a floor's config has a `regions` block. Every other world, the ordinary
overworld included, has no map and the exact terrain it always had (runGenBench fingerprint
`586d31957d544d58` before and after).

## A floor's `regions` block

In the floor config (the `floor` of a `grandatlas:atlas` biome source, docs/FLOOR_API.md):

```json
"regions": {
  "guaranteed": [ { "region": "floorbound:canyon", "count": 1 }, { "region": "floorbound:mine", "count": 2 } ],
  "fill": [ { "region": "floorbound:grove_hollow", "weight": 3 }, { "region": "floorbound:ruin_field", "weight": 2 } ],
  "density": 0.35,
  "max_depth": 4,
  "spacing": 48
}
```

| Field | Default | Meaning |
|---|---|---|
| `guaranteed` | `[]` | Placed first, largest first, each at the best spot for its land rules. If none fits, the closest fit (the log and `/grandatlas region list` say so). |
| `fill` | `[]` | Weighted picks for the rest of the land |
| `density` | 0.35 | Share of the land the top-level regions cover before the fill stops. It also stops after 30 misses in a row; the log then says how much land each fill type accepts |
| `max_depth` | 4 | Deepest nesting of children (the top level is 0) |
| `spacing` | 48 | Blocks kept between siblings that may not overlap |

In code: `FloorConfig.builder()...regions(FloorRegions.of(guaranteed, fill))`, or the full
`new FloorRegions(guaranteed, fill, density, maxDepth, spacing)`. The old four-part `FloorConfig`
constructor still works (no regions).

## A region type: `data/<ns>/grandatlas/region/<path>.json`

A datapack registry (`grandatlas:region`), loaded with the world. Floorbound's types go in
`data/floorbound/grandatlas/region/`.

```json
{
  "size": [120, 240],
  "aspect": [0.35, 0.6],
  "land": { "biomes": ["#minecraft:is_badlands", "minecraft:savanna"], "min_height": 70, "max_height": 400,
            "water": "avoid", "slope": [0, 0.8] },
  "overlap": "none",
  "children": [
    { "region": "floorbound:ravine", "count": [0, 2] },
    { "region": "floorbound:cave", "count": 1 },
    { "region": "floorbound:small_inlet", "chance": 0.5 }
  ],
  "sockets": [ { "name": "dungeon_entrance", "on": "cave_wall", "count": 1 } ],
  "reserve": false,
  "on_pad": -1
}
```

| Field | Default | Meaning |
|---|---|---|
| `size` | required | Footprint length in blocks: a number or `[min, max]` |
| `aspect` | `[0.5, 0.9]` | Width as a share of the length |
| `land.biomes` | any | Biome ids or `#tags`, judged on the floor's real biomes (after its theme) |
| `land.min_height`, `land.max_height` | none | Ground height limits |
| `land.water` | `any` | `avoid` (no river or lake water in it), `near` (wants some), `any` |
| `land.slope` | any | `[min, max]` blocks up per block across, measured over 16 blocks |
| `overlap` | `none` | `none` / `children`: never overlaps a sibling; `any`: may overlap |
| `children` | `[]` | `region`, `count` (number or `[min, max]`, default 1), `chance` (each one, default 1) |
| `sockets` | `[]` | `name`, `on` (`center`, `surface`, or a carved place such as `cave_wall`), `count` (default 1) |
| `reserve` | false | A socket-only region: it only reserves its space and exposes sockets (REG-34) |
| `on_pad` | -1 | Sits on the floor pad with this index (a town on the hub pad); its children may stand on the pad |

The land rules are tested at 17 points over a footprint; it fits where 60% of them pass. A footprint is
a rotated ellipse with a wobbled edge, kept off the rim, the lip (falloff + 48 blocks) and every pad
but its own, and inside its parent.

**Sockets in R1:** `center` is the footprint's middle; anything else is the levellest dry spot inside
the region, at least 8 blocks from other sockets. `cave_wall` and other carved places fall back to that
until the carvers can give a real wall point (R3).

## The Java API: `com.seaweed.grandatlas.api`

```java
boolean has = GrandAtlasRegions.hasRegions(level);
List<RegionInfo> chain = GrandAtlasRegions.chainAt(level, x, y, z);   // innermost first; y unused until R3
Optional<RegionInfo> here = GrandAtlasRegions.at(level, pos);
List<RegionInfo> all = GrandAtlasRegions.all(level);                  // parents before children
List<RegionInfo> kids = GrandAtlasRegions.children(level, index);
List<RegionSocket> doors = GrandAtlasRegions.sockets(level, "dungeon_entrance");
List<RegionSocket> mine = GrandAtlasRegions.socketsOf(level, index);
Optional<RegionInfo> canyon = GrandAtlasRegions.nearest(level, ResourceLocation.parse("floorbound:canyon"), pos);
```

- `RegionInfo`: `index`, `type`, `depth`, `parent` (-1 at the top), `centerX/Z`, `length`, `width`,
  `angle`, a bounding box (`minX`, `minZ`, `maxX`, `maxZ`), `nameSeed` (the same on every machine, for
  names), `closestFit`.
- `RegionSocket`: `name`, `on`, `pos` (the first air block over the planned ground, before trees and
  structures), `region` (its owner's index).
- The map is built once as the server starts (about 0.3–0.6 s for a 2 km floor) and is read-only after.
  `chainAt` costs well under a microsecond (0.6 µs measured), fine for mob spawns and the HUD.
- Same world seed, same floor config, same region files: the same map, indices and all.

## Commands (permission level 2)

- `/grandatlas region here`: the chain where you stand, with each region's sockets
- `/grandatlas region list`: counts by type, and anything the placer had to say
- `/grandatlas region map`: a top-down PNG in the world folder, `grandatlas/regions_<dimension>.png`
- `/grandatlas region locate <type>`: the nearest region of a type

## Testing

- **Core:** the `regions` self-check in checkCore (core/region/TestRegions: the user's example tree on
  24 test floors): the same map twice, every guarantee placed, nothing past the lip or on a pad, every
  child inside its parent. `gradlew finProbe -q "-Pargs=regions <png> [floors]"` draws the first floor
  and sweeps the rest.
- **Game:** `gradlew :mc1211:runRegionCheck` boots a server in `mc1211/run-floor` with the test floor
  (whose config has a `regions` block and whose types are `data/grandatlas/grandatlas/region/test_*.json`,
  left out of `-Prelease` builds), checks the map and the API, and writes
  `run-floor/grandatlas/region_check.txt` and `region_map.png`. No chunks are generated.

checkCore (2026-12-03): 24 floors, 7,504 regions, 8,723 sockets; the same map twice; no guarantee without
room or by closest fit; no edge point past the lip, on a pad or outside its parent.

First game result (2026-12-03): 218 regions and 350 sockets on the test floor, built in 585 ms; the same map
from a second build; town 1 of 1, canyon 1 of 1, mines 2 of 2; no edge point past the lip, on the pad
or outside its parent; the API's chain at 20,000 random points matches the map exactly (0.61 µs a
call); every socket on the planned ground inside its region; the dungeon entrance's chain reads
dungeon < cave < canyon. runGenBench fingerprint unchanged (`586d31957d544d58`), CPU per chunk 322 ms
against 349 ms for the commit before on the same machine that day.
