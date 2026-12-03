# Floor API (1.21.1)

Grand Atlas can generate more than one world from one seed, and can generate a world that is a
bounded island instead of an endless continent. This is for **Floorbound** (the SAO-style stack of
floors, `G:\SeaWeed League\floorbound`, docs/REQUIREMENTS.md §3.1): every floor is its own
dimension, Floor 1 replaces `minecraft:overworld`, and Floors 2..N are `floorbound:floor_N`. Built
2026-12-02 on the `floor-api` branch, mc1211 only (the 26.3 build is dropped).

A **floor** is a dimension that uses Grand Atlas's generator (the `grandatlas:atlas` biome source
with Grand Atlas's noise settings, `minecraft:overworld`) and carries a **floor config**:

| Part | What it does | GA-API |
|---|---|---|
| `salt` | Mixed into the terrain seed: a different world per floor from one world seed | 1 |
| `shape` | A disc: normal terrain inside, a floating island's rim and underside, air outside | 2 |
| `theme` | The biomes allowed (ids or tags); landforms, macros and features left out; no sea | 3 |
| `pads` | Level ground for landmarks (hub town, labyrinth tower, gate) that blends into the land | 4 |

The config goes in the dimension's JSON (the `floor` field of its biome source) or in code
(`GrandAtlasFloors.register`, GA-API-5). A dimension with no floor config is an ordinary Grand Atlas
world, **with exactly the terrain it always had** (see "Default worlds are unchanged" below).

## The JSON format

A floor is an ordinary dimension file. Everything Grand Atlas needs sits in the biome source:

```json
{
  "type": "minecraft:overworld",
  "generator": {
    "type": "minecraft:noise",
    "settings": "minecraft:overworld",
    "biome_source": {
      "type": "grandatlas:atlas",
      "floor": {
        "salt": "floorbound:floor_2",
        "shape": {
          "type": "disc",
          "center_x": 0,
          "center_z": 0,
          "radius": 2000,
          "falloff": 96,
          "rim_y": 67,
          "underside_depth": 600,
          "underside_width": 1100
        },
        "theme": {
          "biomes": ["#minecraft:is_forest", "minecraft:plains", "minecraft:meadow", "minecraft:river"],
          "replace": {"minecraft:swamp": "minecraft:dark_forest"},
          "exclude": ["volcanic_wastes", "volcanic_chain", "dune_sea", "rock_desert", "playa", "crater"],
          "oceans": false,
          "keep_underground": false
        },
        "pads": [
          {"x": 0, "z": 0, "radius": 64},
          {"x": 900, "z": -400, "radius": 40, "y": 110, "blend": 32},
          {"x": -700, "z": 650, "radius": 24}
        ]
      }
    }
  }
}
```

Save it as `data/floorbound/dimension/floor_2.json` for Floor 2, or as
`data/minecraft/dimension/overworld.json` for Floor 1 (see "Replacing the overworld").

- `"type": "minecraft:overworld"` is the dimension type: Grand Atlas's overworld type, y -512 to 1024.
  A floor may use its own dimension type (sky, light, ambient) as long as its height is the same.
- `"settings": "minecraft:overworld"` is Grand Atlas's noise settings. Every floor shares them; the
  salt is what makes the floors differ. **Don't copy the noise settings per floor.**
- The usual `"biomes"` table (BiomeKind id to biome) may be left out: every kind then takes its
  default biome. Give it only to remap biomes for every floor at once.

### `salt` (GA-API-1)

A number, used as it is, or a string, hashed (64-bit FNV-1a of its UTF-8 bytes, the same on every
machine). The core seed becomes `mix(coreSeed ^ mix(salt ^ k))`. Left out, the core seed is the world
seed's own, so a floor without a salt has the overworld's terrain (only its shape, theme and pads
differ). Two dimensions with the same salt and the same shape, theme and pads share one terrain core.

### `shape` (GA-API-2)

| Field | Default | Meaning |
|---|---|---|
| `type` | `"disc"` | The only shape for now |
| `center_x`, `center_z` | 0 | The disc's centre |
| `radius` | required | Blocks from the centre to the rim. The rim wobbles about 5% with the angle and frays a few blocks, so it never reads as a drawn circle |
| `falloff` | 96 | How far in from the rim the ground starts to round off |
| `rim_y` | 67 | The height the ground comes down to at the rim, where the underside starts |
| `underside_depth` | 600 | How far under `rim_y` the underside reaches at its deepest (it stops at the world's floor, y -512) |
| `underside_width` | 55% of the radius | How far in from the rim the underside takes to reach that depth |

From the rim inward (core/Floor):

- **Outside the rim:** air from the top of the world to the bottom. No sea fills it, no lava at the bottom.
- **The falloff** (the outer `falloff` blocks): the ground rounds over like the shoulder of a hill,
  down to `rim_y` at the rim, with a little roughness. Dry: no rivers, lakes, ponds, hoodoos or other
  meso features. Mountains that reach the rim are rounded down over the same band, so they end in a
  steep, rocky edge.
- **The lip** (48 blocks inside the falloff): the ground is lifted out of any river, lake or sea that
  reaches it, to two blocks over the water (and at least `sea level + 2`). Water that runs toward the
  rim ends against rising ground, as against a dam; nothing ever spills over the edge.
- **The river network** sees the lip and falloff as a wall (and the void as high ground), so it
  routes its rivers inward to lakes and away from the edge. With `oceans: false` every river ends in
  a lake.
- **The underside:** a few blocks thick at the rim, deepening inward as a rough bowl, lumpy and hung
  with points of rock. The ten blocks over the underside are kept solid whatever the caves do, so no
  cave opens out of the bottom of the island. Where the bowl reaches the world's floor the island is
  solid down to the usual bedrock, with all its caves and the -512 floor as in any Grand Atlas world.
- **Grand Atlas's own features** (the underground's lakes and flooded caves, the deep network's
  dressing, boulders, rock formations) are planned by the core for an endless world. Near the rim and
  over a shallow underside they get the level through a guard (world/FloorGuard) that drops anything
  set past the rim (a tree's leaves and logs may lean a few blocks out) or under the underside, and
  turns a fluid set in the shell or within a few blocks of the rim into rock, so the rest of that
  water stays shut in. The first floor check without it found river water and deepslate hanging in
  the air under the island and past the rim.
- **Set pieces, mega-caverns, karst systems and sky isles** only stand where their whole footprint is
  on the floor, clear of the rim and above the underside. **Structures** past the rim or through the
  underside lose the pieces that would be there (a surface structure that doesn't fit is dropped
  whole, so there are no half villages).

### `theme` (GA-API-3)

| Field | Default | Meaning |
|---|---|---|
| `biomes` | `[]` (all) | Biomes allowed, by id (`"minecraft:plains"`) or tag (`"#minecraft:is_forest"`) |
| `replace` | `{}` | What a biome that isn't allowed becomes, by id: `{"minecraft:desert": "minecraft:plains"}` |
| `exclude` | `[]` | Landforms, macros and features left out (ids below) |
| `oceans` | `true` | `false`: the whole floor is land, no sea and no coasts |
| `keep_underground` | `false` | `true`: the cave biomes stay as Grand Atlas places them |

**Biomes.** A biome Grand Atlas would place that isn't allowed becomes its `replace` choice, else the
allowed biome nearest it in climate (temperature and rainfall), keeping sea to sea, rivers to rivers,
shores to shores, land to land and caves to caves where the list allows. Worked out once as the
dimension is built; the log says what Grand Atlas's biomes map into
(`Grand Atlas floor theme: 11 biomes allowed; ...`). Tags count the biomes in them as the server
loads, so a tag another mod adds to works. Only the allowed biomes are "possible" biomes, so only their
structures and features are placed. Other mods' biomes (TerraBlender, M8) are mapped the same way.

Note that Grand Atlas adds its own biomes to the vanilla tags: `#minecraft:is_forest` includes Cloud
Forest, Silverwood, Glimmer Vale and Grove. List biomes by id for an exact set.

**Landforms.** `exclude` takes:

- landforms: `ordinary_lowlands`, `ordinary_hills`, `ordinary_highlands`, `megarange`,
  `canyon_plateau`, `dune_sea`, `playa`, `rock_desert`, `misty_peaks`, `volcanic_wastes`,
  `silverwood`, `glimmer_vale`, `tepui`, `rift_valley`, `rainbow_mountains` (a province that would
  have taken one picks among the rest; lowlands if none is left);
- macros: `great_plateau`, `massif`, `basin`, `elevated_mesa`, `crater`, `monolith`, `fault_block`,
  `shattered_plateau`, `great_sinkhole`, `horn`, `spire_crown`, `coiled_peak`, `sundered_land`,
  `sky_pillar`;
- features: `volcanic_chain` (the sea's volcanic island chains, which with `oceans: false` stand on
  land as lone cones), `sky_isles`, `set_pieces` (the Hollow, the Great Geode, Titan's grave, the
  Aurora Vault, the Worldroot, the Hanging Mountains), `mega_caverns`.

(The ids are those `/grandatlas where` shows. Check `Landform.id()` and `Macro.id()` for new ones.)

`oceans: false` keeps the continentalness past the coast band everywhere (WorldField's `landMin`), so
the low country becomes lowland at about y 80 and there is no coast model at all. With oceans allowed,
a sea that reaches the rim is closed off by the lip as an inland sea.

### `pads` (GA-API-4)

| Field | Default | Meaning |
|---|---|---|
| `x`, `z` | required | The pad's centre |
| `radius` | required | The flat part's radius |
| `y` | natural ground | The top block's height. Left out: the land before rivers, averaged over the pad (never under sea level + 2) |
| `blend` | half the radius, at least 16 | Blocks over which the pad eases back into the land |

Inside a pad the ground is level at `y` (its top block is exactly `y`); over the blend band it eases
into the land with a smoothstep. On a pad: no 3D roughness or standing rock, no meso features, no cave
mouths within 16 blocks of the surface, no river or lake (water reaching into the band ends against
ground a block over it, as at the lip). The river network sees each pad as a mound and goes round it.
Set pieces, mega-caverns, karst systems and sky isles keep off pads (the same footprint test as the
rim, `Floor.holds`), and worldgen structures that would touch a pad are left out (like the guarded
cores of the set pieces, `SetPieces.guarded`, in mixin/StructureMixin). Trees and plants from the
biome still grow on a pad; clear them when building there.

## The Java API (GA-API-5)

Package `com.seaweed.grandatlas.api` (mc1211). Everything else in Grand Atlas may change between
versions; this package is the stable surface.

| Type | What it is |
|---|---|
| `FloorConfig` | The whole config (salt, shape, theme, pads), with its `CODEC` and a `builder()` |
| `FloorShape` | The disc; `FloorShape.disc(x, z, radius)` for the defaults |
| `FloorTheme` | Biomes, replacements, exclusions, oceans; `FloorTheme.ANY` allows everything |
| `FloorPad` | One pad; `FloorPad.at(x, z, radius)` or `at(x, z, radius, y)` |
| `GrandAtlasFloors` | Register floors in code and read a level's floor |

```java
// In your mod's constructor or common setup (before the server builds its levels):
GrandAtlasFloors.register(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("floorbound:floor_2")),
        FloorConfig.builder()
                .salt("floorbound:floor_2")
                .disc(0, 0, 2000)
                .theme(new FloorTheme(List.of("#minecraft:is_forest", "minecraft:plains"), Map.of(),
                        List.of("volcanic_wastes", "volcanic_chain"), false, false))
                .pad(FloorPad.at(0, 0, 64))
                .pad(FloorPad.at(900, -400, 40, 110))
                .build());

// Once the server runs:
ServerLevel level = server.getLevel(floorKey);
Optional<FloorConfig> config = GrandAtlasFloors.config(level);   // the floor in effect (code or JSON)
List<FloorPad> pads = GrandAtlasFloors.pads(level);                // with each pad's level filled in
OptionalInt ground = GrandAtlasFloors.surfaceHeight(level, x, z);  // the planned top solid block
OptionalInt water = GrandAtlasFloors.waterHeight(level, x, z);     // river, lake or sea surface over it
boolean on = GrandAtlasFloors.isOnFloor(level, x, z);              // inside the rim's real outline
OptionalDouble toRim = GrandAtlasFloors.distanceToRim(level, x, z);
```

- `register` wins over the JSON `floor` for that dimension. The dimension must still use Grand
  Atlas's generator in its JSON (a dimension file is still needed for Floors 2..N; for Floor 1 Grand
  Atlas's own overworld file serves). Registering `minecraft:overworld` makes Grand Atlas's overworld
  the floor, with no JSON at all.
- `surfaceHeight` reads the terrain core's plan: the ground after rivers and lakes are cut, before
  caves, structures and trees. It costs about one column of world generation the first time (cached
  per thread after), so it's fine for placing landmarks and teleport targets, not for every block of
  a big area every tick.
- Everything is safe on the server thread once the server has started.

## Replacing the overworld (GA-API-6)

Grand Atlas ships `data/minecraft/dimension/overworld.json`. Three ways for Floorbound's Floor 1 to
take its place, any of which works:

1. **Register the overworld in code** (simplest): `GrandAtlasFloors.register(Level.OVERWORLD, floor1)`.
   Grand Atlas's own overworld file then makes the floor, salt, shape, theme, pads and all. No JSON,
   no load-order question.
2. **Ship `data/minecraft/dimension/overworld.json` in Floorbound, loaded after Grand Atlas.** NeoForge
   stacks mod data in mod-list order and the later one wins; the mod list is sorted by dependencies,
   so Floorbound's `neoforge.mods.toml` must say:
   ```toml
   [[dependencies.floorbound]]
   modId = "grandatlas"
   type = "required"
   versionRange = "[1.1,)"
   ordering = "AFTER"
   side = "BOTH"
   ```
   Without `ordering = "AFTER"` the order is not guaranteed (by name, `floorbound` comes before
   `grandatlas`, and Grand Atlas's file would win). A datapack in the world's `datapacks/` folder
   always wins over every mod.
3. **Config switch:** `config/grandatlas-common.toml`, `[overworld] enabled = false`. Grand Atlas's
   overworld file carries a NeoForge condition (`grandatlas:overworld_enabled`, world/OverworldCondition)
   and is skipped, so whatever else supplies the overworld is the only one. With it off and nothing
   else, the world preset's overworld is used (on Grand Atlas's noise settings, with vanilla's biome
   source).

The dimension type and noise settings Grand Atlas overrides (`minecraft:overworld`) stay Grand
Atlas's in all three, which is what a floor needs.

On a bounded overworld, Grand Atlas chooses the world spawn on the floor (world/SpawnChooser), well in
from the rim, or the disc's centre if nothing suits. Floorbound will likely set its own (the hub pad).

## Default worlds are unchanged

With no floor config, every new code path is behind `floor.active()` / `floor.bounded()` (false) or
an empty exclusion list, and the core seed is the old one. Proved with the block fingerprint of
`gradlew :mc1211:runGenBench` (debug/GenBench: 625 chunks to features at chunk 256 256 on a fresh
world, every block state on a 4-block grid hashed):

| Run | Fingerprint | CPU per chunk |
|---|---|---|
| Before (1.1.0, 6ca1dc7) | `586d31957d544d58` | 286 ms |
| After, first version | `586d31957d544d58` | 268 ms |
| After, final (with the feature guard, spring and aquifer rules) | `586d31957d544d58` | 258 ms |

Same fingerprint every time: the default terrain is block for block what it was. CPU per chunk moves
by about 10% from run to run on this machine, so the timings show no cost, not a speed-up. (Each
run on a fresh `run-bench/bench`, with `grandatlas:test_floor` loaded alongside but not generated.)

## Testing

- `grandatlas:test_floor` (mc1211/src/main/resources/data/grandatlas/dimension/test_floor.json):
  salt "test", radius 2000, a pad at 0 0 radius 48, a forest/plains/meadow theme, no oceans, no
  volcanoes. **Test builds only:** `-Prelease` leaves it out, as it does Domus Mortus.
- `gradlew :mc1211:runFloorCheck` (debug/FloorCheck): boots a server in `mc1211/run-floor`
  (delete `run-floor/floor` first), generates four strips across the rim and the square round the pad,
  and writes `run-floor/grandatlas/floor_check.txt`: salt (ground heights against the overworld's),
  void past the rim, underside against the plan, fluids open to the air, the pad's levelness, the
  biomes at the surface, and the API's answers. Result on 2026-12-02 (373 chunks, 142 s):
  - salt: 0 of 169 sample points share the overworld's ground height;
  - void: 22,617 columns past the rim hold 1,802 blocks, all but 16 of them the leaves and logs of
    trees by the edge leaning out (the 16: snow on those leaves);
  - underside: in 3,687 of 3,750 columns within 400 of the rim the lowest block is within 3 of the
    planned underside (mean error 0.7 blocks);
  - fluids: none open toward the void, none within 59 blocks of the rim (447 open faces inside the
    island, in its caves, as in any Grand Atlas world);
  - pad: level at y 382 (the natural ground there is a mountain top), 1,793 points within one block;
  - biomes: plains, meadow, grove, birch, old-growth birch, dark forest and forest only.
- `gradlew :mc1211:runFloorLook` (client/FloorLook): joins `run/saves/floor-test` (a level.dat only),
  screenshots the test floor from the air at the rim, under it, on the ground by the rim and at the
  pad, into `run/screenshots/floor_*.png`, then quits. Looked at 2026-12-02: from the air the rim
  reads as the edge of a floating island, rock faces rounding down to it; from under it, a rough
  hanging bowl with points of rock, fading into the dark below. The pad at the centre landed on a
  mountain top (its natural height, y 382), so it stands as a level top on a steep plinth. The wide
  view from 400 up loaded nothing in its 30 seconds (too far out for the render distance) and needs
  moving in.

## Limits and what's left

- **Discs only.** Other shapes (a polygon, a heightmap mask, an island chain) would replace
  `Floor.edge`; everything else measures from it.
- **Landform limits are by exclusion only.** There is no "only these landforms" list, and climate
  isn't steered (a floor that excludes every warm landform still has warm climate zones, so their
  biomes are mapped by the theme). Steering climate per floor would mean offsetting
  WorldField's temperature and humidity, which every province choice reads.
- **One fallback core.** Callers that hand the biome source a sampler that isn't the level's (some
  mods do) get the ordinary world's core; on a floor they'd see the overworld's biomes.
- **Pads on steep ground.** A pad at the natural height on a summit or slope is a level top with a
  short blend, so it stands on a plinth or sits in a cut. Give a pad its `y` and a wider `blend` where
  the ground is steep, or place pads on gentler ground. Blending by slope is not done.
- **Pads and water.** A lake's level is set by the land round it; a lake whose basin reaches a pad's
  band ends against the pad's raised edge rather than going round it. The river network avoids pads,
  but a lake can still touch one. Trees and plants grow on pads.
- **Rivers on no-sea floors** all end in lakes (there is no sea to reach). On some floors that means
  more and bigger lakes than an ordinary world.
- **Existing floor worlds:** changing a floor's salt, shape or pads changes its terrain, and chunks
  already generated keep the old.
- Not seen in game by the user yet.
