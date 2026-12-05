# Regions (1.21.1): reference

A **region map** sorts the land into a tree of named areas: guaranteed regions first, a weighted fill
after, and children inside their parents. Grand Atlas places them, will dress them (D2) and exposes them
through an API. Plan and decisions: docs/REGIONS_PLAN.md.

**Built so far (R1, D1, D2):** the map on floors and in ordinary endless worlds, guarantees, fill,
children, sockets, the API, commands, a PNG, and the dressing: pieces built into the world, clearings
kept free of trees, and the ten approved region types in Grand Atlas's overworld.

A world has regions when its dimension file has a `regions` block (beside `biomes` in its
`grandatlas:atlas` biome source) and `[regions] enabled` is on in `config/grandatlas-common.toml` (the
default), or when it is a floor whose config has one. Grand Atlas's overworld has one. With the switch
off, worlds generate exactly as 1.1.0 did (runGenBench fingerprint `586d31957d544d58`; with regions on it
is `26f10174000f0439`, the same run after run).

**Endless worlds** build the map of each 1024-block area the first time anything asks (about 50 ms in
game), then keep it. Every region keeps 32 blocks inside its area, so areas never need their neighbours:
an area's map depends only on the world seed, the spec and its own land, whatever order areas are built
in. Open sea is not land for a region. Guarantees are per area there, and an area with no land that fits
goes without (on a floor a guarantee always appears, by closest fit if need be).

## The `regions` block

In an ordinary world, beside `biomes` in the `grandatlas:atlas` biome source of its dimension file; on a
floor, in the floor config (the `floor` of that biome source, docs/FLOOR_API.md). Density and
guarantees count per 1024-block area in an endless world, over the whole disc on a floor:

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

## Dressing (D2)

A region type's `dressing` is a list of pieces, built into the world by the `grandatlas:region_dressing`
feature (surface_structures step, before trees and plants). Objects are built whole by the chunk holding
their anchor (they reach at most 16 blocks past it); spreads go column by column. Everything a piece
decides comes from the region's seed, so the result doesn't depend on chunk order (runGenBench gives the
same fingerprint run after run).

`clear` keeps trees and huge mushrooms (vanilla, mods using `minecraft:tree`, and Grand Atlas's own
tree templates) out to that many times the footprint: 1.8 keeps a ring clear round a campsite so the
canopies round it don't close over the fire. A piece's own trees are let through. A tree rooted outside is
kept out too when its crown would reach in (about 7 blocks for the big two-by-two trees and dark oaks, 5 for
fancy and forked ones, 3 otherwise), and so is any of Grand Atlas's rock formations or tree templates whose
footprint touches the clearing.

Palette words resolve by the biome at the region's centre: `$log`, `$wood`, `$stripped_log`, `$planks`,
`$slab`, `$fence`, `$leaves`, `$sapling` (oak, spruce in taiga and snowy land, acacia in savanna, jungle,
birch, dark oak, cherry, mangrove), `$canvas` (white wool, brown in dry country). Any block may carry
properties: `"$leaves[persistent=true]"`.

| Piece | What it builds | Fields (defaults) |
|---|---|---|
| `fire_ring` | Campfire (usually out) in a ring of packed earth | `radius` 3, `lit_chance` 0.25, `path` dirt path |
| `log_seats` | Logs laid round the centre along the circle | `count` [3,4], `distance` 3, `length` 3, `block` $log |
| `tent` | A-frame shelter, open at the front | `distance` [5,7], `length` 4, `block` $canvas |
| `props` | Single blocks round the centre | `blocks`, `count` [2,3], `distance` [3,6] |
| `stumps` | Stumps, some with a slab on top | `count` [4,7], `height` [1,2], `within` 0.8, `block` $log |
| `log_pile` | Stacked logs | `length` 4, `width` 3, `height` 2, `within` 0.6 |
| `fallen_log` | Huge hollow trunk along the region, moss, root plate, stump | `length` [18,26], `moss`, `roots`, `stump` |
| `fairy_ring` | Mushrooms on podzol in a ring, dark soil inside, a huge mushroom beside | `radius` [4,6], `mushrooms`, `inner`, `huge` |
| `ribcage` | Spine, arching ribs and half-sunk skull | `length` [14,18], `block` bone block, `sink` coarse dirt |
| `ruin` | Broken walls, doorway, vines, leaf litter, fallen pillar | `size` [7,9], `blocks`, `vines`, `floor` |
| `boulders` | Rough boulders, some mossy (also leaf bushes) | `count` [6,12], `size` [1,3], `blocks`, `moss` 0.5 |
| `feature` | A configured feature (tree, huge mushroom) | `feature`, `at` (center, ring, scatter), `count`, `within` |
| `ground` | Patches of a block in the ground's top (smooth noise) | `block`, `scale` 4, `threshold` 0.6, `within`, `on` |
| `plants` | Plants by weight where they can grow | `blocks` (ids or {block, weight}), `density` 0.1, `ring` [0,1] |
| `drifts` | Drifts of one flower each, as meadows grow | `flowers`, `count` [4,5], `radius` [5,8], `density` 0.6 |

`within` and `ring` are shares of the footprint (0 centre, 1 edge). Regions also keep off Grand Atlas's
meso sites and set pieces.

**The ten region types** (`data/grandatlas/grandatlas/region/`, approved in the Region Dressing review,
2026-12-04): `old_campsite`, `woodcutters_clearing`, `fallen_giant`, `fairy_circle`, `berry_thicket`,
`boulder_scree`, `bone_yard`, `overgrown_ruin`, `beehive_grove`, `flower_meadow`. Grand Atlas's overworld
lists them in its `regions` block (fill weights after the approved frequencies, density 0.01 a 1024-block
area).

## The Java API: `com.seaweed.grandatlas.api`

```java
boolean has = GrandAtlasRegions.hasRegions(level);
boolean floor = GrandAtlasRegions.isFinite(level);                    // a floor: one finite map
List<RegionInfo> chain = GrandAtlasRegions.chainAt(level, x, y, z);   // innermost first; y unused for now
Optional<RegionInfo> here = GrandAtlasRegions.at(level, pos);
List<RegionInfo> close = GrandAtlasRegions.near(level, x, z, 256);    // nearest first, any world
List<RegionInfo> all = GrandAtlasRegions.all(level);                  // a floor only (empty in an endless world)
Optional<RegionInfo> one = GrandAtlasRegions.get(level, id);
List<RegionInfo> kids = GrandAtlasRegions.children(level, id);
List<RegionSocket> mine = GrandAtlasRegions.socketsOf(level, id);
List<RegionSocket> fires = GrandAtlasRegions.socketsNear(level, x, z, 256, "campfire"); // null name: all
List<RegionSocket> doors = GrandAtlasRegions.sockets(level, "dungeon_entrance");       // a floor only
Optional<RegionInfo> camp = GrandAtlasRegions.nearest(level, ResourceLocation.parse("grandatlas:old_campsite"), pos); // within 8192
```

- `RegionInfo`: `id` (a long: unique in the level, the same on every machine; an endless world's names its
  area and its number there, a floor's is its index), `type`, `depth`, `parent` (an id, -1 at the top),
  `centerX/Z`, `length`, `width`, `angle`, a bounding box (`minX`, `minZ`, `maxX`, `maxZ`), `nameSeed`,
  `closestFit`.
- `RegionSocket`: `name`, `on`, `pos` (the first air block over the planned ground, before trees and
  structures), `region` (its owner's id).
- A floor's map is built as the server starts (about 0.3–0.6 s for a 2 km floor); an endless world's
  areas when first asked (about 50 ms each, then kept). `chainAt` in a built area costs under a
  microsecond, fine for mob spawns and the HUD. `near`, `socketsNear` and `nearest` build the areas they
  cover.

## Commands (permission level 2)

- `/grandatlas region here`: the chain where you stand, with each region's sockets
- `/grandatlas region list`: counts by type (a floor's whole map, or the areas round you), and anything the placer had to say
- `/grandatlas region map`: a top-down PNG in the world folder, `grandatlas/regions_<dimension>.png` (a floor, or the 4x4 areas round you)
- `/grandatlas region locate <type>`: the nearest region of a type, within 8192 blocks

## Testing

- **Core:** the `regions` self-check in checkCore (core/region/TestRegions: the user's example tree on
  24 test floors): the same map twice, every guarantee placed, nothing past the lip or on a pad, every
  child inside its parent. `gradlew finProbe -q "-Pargs=regions <png> [floors]"` draws the first floor
  and sweeps the rest.
- **Game:** `gradlew :mc1211:runRegionCheck` boots a server in `mc1211/run-floor` with the test floor
  (whose config has a `regions` block and whose types are `data/grandatlas/grandatlas/region/test_*.json`,
  left out of `-Prelease` builds), checks the map and the API, and writes
  `run-floor/grandatlas/region_check.txt` and `region_map.png`. No chunks are generated.

D1 (2026-12-04): `finProbe -q "-Pargs=regionsEndless <png>"` builds 16 areas of an ordinary world with
the test types (about 140 ms an area outside the game) and checks them against a second world built in
reverse order. In the game check: 7 areas of the overworld, 51 ms an area, the same maps in either
build order, no edge point outside its area, two worlds agree at 20,000 random points, an id finds its
region again; the floor results as below; runGenBench fingerprint unchanged (`586d31957d544d58`, 254 ms
per chunk).

checkCore (2026-12-03): 24 floors, 7,504 regions, 8,723 sockets; the same map twice; no guarantee without
room or by closest fit; no edge point past the lip, on a pad or outside its parent.

First game result (2026-12-03): 218 regions and 350 sockets on the test floor, built in 585 ms; the same map
from a second build; town 1 of 1, canyon 1 of 1, mines 2 of 2; no edge point past the lip, on the pad
or outside its parent; the API's chain at 20,000 random points matches the map exactly (0.61 µs a
call); every socket on the planned ground inside its region; the dungeon entrance's chain reads
dungeon < cave < canyon. runGenBench fingerprint unchanged (`586d31957d544d58`), CPU per chunk 322 ms
against 349 ms for the commit before on the same machine that day.
