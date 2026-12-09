# Themes (1.21.1): reference

A **theme** is a large area, 3 to 6 km across, that the world leans one way inside so the whole area
feels like one piece. T1 (1.2.0) brings three environmental themes, approved in the Grand Atlas Themes
review (2026-12-05, `docs/proposals/themes_t1.html`):

| Theme | Settles where the world is already | Draws the climate toward | Its own places |
|---|---|---|---|
| Frostlands (`grandatlas:frostlands`) | cold (temperature under -0.1) | temperature -0.72 | ice spike fields, frozen ponds, snow hut camps (the vanilla igloo) |
| Sand Sea (`grandatlas:sand_sea`) | hot and dry | temperature 0.75, humidity -0.6 | oases, sunken ruins, caravan camps |
| Emerald Tropics (`grandatlas:emerald_tropics`) | hot and wet | temperature 0.72, humidity 0.62 | waterfall grottoes, bamboo groves, overgrown stepped shrines |

T2 (in progress) adds **storybook realms**: whole lands with parts they always have, laid out on a floor
plan ([Realms](#realms-t2) below). Water themes (T3) come later on the same layer.

## How a theme works

- **Where.** The world is cut into 5000-block squares. Each may hold one theme (chance 0.85), centred
  in its middle half on land, picked among the themes whose climate band holds the world's own climate
  there. Up to four spots are tried per square. A theme only strengthens what is already there, so
  snow never lands beside a desert. Everything depends only on the seed, so themes come out the same
  in any order and on every machine.
- **Shape.** A rotated ellipse with a wobbling rim. Its pull is full over the middle 55% of the radius
  and eases to nothing at the rim, so it blends into the land round it over a kilometre or more.
- **Climate.** Inside, the world's temperature and humidity are drawn toward the theme's by up to its
  `strength`. Everything that follows climate follows: biomes, landforms that need heat (dune seas, rock
  deserts, canyon plateaus), karst, the sea's biome off its coast. Outside every theme the world is
  exactly as it was.
- **Places.** In a 1024-block area whose middle lies inside a theme, small regions cover
  `region_density` times their usual share of the land, and each region type's fill weight is
  multiplied by its weight for that theme (`themes` in its file). Types with `theme_only` appear only
  inside the themes they name.

Coverage over 40 km squares on three seeds: 25 to 33% of the land lies in a theme (16 to 21% in a
theme's full-pull heart), Frostlands most often, because cold climate is common. The 50% the design
asks for counts storybook themes too.

## Turning themes on

Themes come with the world's `regions` block (docs/REGIONS.md) and the `[regions] enabled` switch.
Grand Atlas's overworld lists the three T1 themes:

```json
"regions": {
  "fill": [ ... ],
  "density": 0.01,
  "themes": { "list": ["grandatlas:frostlands", "grandatlas:sand_sea", "grandatlas:emerald_tropics"], "cell": 5000, "chance": 0.85 }
}
```

The themes are read when the world's terrain core is built, so the switch takes effect on the next world
start. With the switch off the world generates exactly as 1.1.0 did. Existing worlds: chunks generated
after themes are on follow them, so a theme's edge can meet old terrain at a seam.

## A theme file

`data/<ns>/grandatlas/theme/<path>.json`, the datapack registry `grandatlas:theme`:

```json
{
  "size": [3000, 6000], "aspect": [0.55, 0.9],
  "climate": { "temperature": [-1, -0.1], "humidity": [-1, 1] },
  "steer": { "temperature": -0.72, "strength": 0.9 },
  "weight": 1,
  "region_density": 1.5
}
```

| Field | Default | Meaning |
|---|---|---|
| `size` | [3000, 6000] | length, blocks (capped at 1.1 squares) |
| `aspect` | [0.55, 0.9] | width as a share of the length |
| `climate` | anything | the world's own temperature and humidity (-1..1) at its centre |
| `steer` | none | the temperature and humidity it draws toward (either may be left out), and `strength` 0..1 at its heart |
| `weight` | 1 | how often it is picked among the themes that suit a spot |
| `region_density` | 1 | small regions cover this many times their usual share of its land |

In a region type: `"themes": { "grandatlas:sand_sea": 2.5 }` multiplies its fill weight inside that
theme (1 if not named), and `"theme_only": true` keeps it to the themes it names.

## Commands and API

`/grandatlas theme here | list | locate <theme>`: the theme where you stand and its pull, the themes within
about 15 km, the nearest theme of a kind. In code: `AtlasCore.world().themes()` (`core/theme/ThemeField`):
`at(x, z)` gives the theme pulling hardest and its weight, `cell(i, j)` the theme of a square.

## Realms (T2)

A **realm** is a storybook land, 3 to 10 km across, with parts it always has on a floor plan: a castle
at the heart, a great plateau to its south, snow mountains north-west, and so on. Approved in the T2
review (2026-12-07, `docs/proposals/themes_t2.html`). Designs are original: inspired by famous lands,
with no names or pieces taken from them.

| Realm | Size | Its parts |
|---|---|---|
| Crownlands (`grandatlas:crownlands`), flagship | 8 to 10 km | castle on a crowned hill (heart), great plateau (always due south), forest (north), volcano (NE), snow range (NW), desert (SW), misty needle country (E), a hidden valley, the Sundered Pair (two split peaks), a lake, tropics (SE) |
| Ashen Reach (`grandatlas:ashen_reach`) | 3 to 6 km | a jagged mountain ring with one gate, a spire at the heart, a volcano, a marsh outside the gate |
| Glass Waste (`grandatlas:glass_waste`) | 3 to 6 km | a dune sea throughout, a buried city near the heart, a salt pan, three refuge mesas |
| Fey Hollow (`grandatlas:fey_hollow`) | 3 to 4.5 km | a court mound at the heart, a pool, barrows |

### How a realm works

- **Where.** The world is cut into squares wide enough to hold the largest realm between its neighbours
  (16 km, or 1.7 times the widest realm). Each may hold one realm (chance 0.85), centred in the middle
  of its square, so realms never touch. A realm needs room, not a climate: 72% of its disc on land, and
  every required part's spot on land (its heart and 6 of 8 points round its rim). It is placed whole or
  not at all; eight tries per square, half at its smallest size. Flagships are `flagship_share` of all
  realms (16 to 27% on three seeds); a square that can't fit a flagship falls back to another realm.
- **Floor plan.** Each part has a compass bearing (degrees clockwise from north), a distance and a size
  as shares of the realm's radius. Fixed parts (`wander` 0) keep their place exactly; wandering parts
  move up to about 25° round and 15% in or out, and no two parts overlap. Realms with `rotate` turn their
  whole plan; the Crownlands never do, so the plateau is always south of the castle.
- **Climate.** The realm draws its open ground toward its own climate, and each part toward its own (the
  snow cold, the desert hot and dry). A part's edge is warped and wobbles, so it reads as country, not a
  circle. A T1 theme whose heart a realm takes is dropped; one beside it fades under the realm's pull.
  Outside every realm the climate is exactly the themes-only world's.
- **Places.** The realm's open ground gets the small regions of its `places` theme (or counts as a theme
  of its own, with its `region_density`); a part with `places` gets that T1 theme's (igloos in the snow,
  oases in the desert).
- **Ground.** Each part's `terrain` (below) shapes it. Inside a realm the world picks only quiet
  landforms (lowlands, hills, highlands) where no part asks for one, and no ordinary macro landform comes
  within a realm's reach, so the floor plan isn't lost under whatever the world would have put there.
  Shapes are laid on before the rivers are routed: rivers find their way round and through them, still
  reach the sea, and their water stays contained.

### Part terrain

| `terrain` | What it makes |
|---|---|
| `landform:<id>` | every province over the part is that landform (`volcanic_wastes`, `megarange`, `dune_sea`, `misty_peaks`, `playa`, ...); the province holding its heart always is. Volcanic wastes also get one great cone at the heart (about 380 to 460 tall). On a realm: its whole ground |
| `macro:great_plateau` | a Great Plateau sited on the part (radius at least 1200), with its summit, lake and waterfall river |
| `shape:crown_hill` | a broad hill, its crown flat 60 over the country round it (for a castle) |
| `shape:hidden_valley` | a ring of ridges with one gap facing the realm's heart, the floor inside calmed |
| `shape:twin_peaks` | one pyramid mountain (about 380 tall) split at its summit by a cleft toward the realm's heart: strata ledges at the same heights both sides, bare rock (meadow biome, no woods), low rocky hills beside it. The cleft is a 3D sculpt (below): a crack at the top, a bulge in the middle, pinched, opening onto a path at the foot, with jutting points and overhangs; shallow undercuts under the ledges |
| `shape:lake` | a broad calm hollow round a bowl, about half the part across with a lobed, bayed outline, that the river network fills as a lake; its raised shore is at least 70-110 blocks wide, no fjord may cut it, and the routing funnels rivers in the bowl into it (core/RealmTerrain lakeQ, lakeFunnel; hydro/Drainage RealmLakes) |
| `shape:spire_knoll` | a steep knoll about 200 tall |
| `shape:mound` / `shape:mounds` | a low round hill / up to seven barrows |
| `shape:marsh` | flat wet ground a block over its water table with low hummocks; ragged shallow pools over its flat middle, kept off river banks (marshPool) |
| `shape:pass` | ground calmed |
| `shape:mesa` | a sheer flat-topped rock 55 over the country round it |
| `shape:ring` (on a realm) | a jagged mountain ring just inside the rim, broken once at its `gate` part |

### Landmark sites and sightlines (phase 3)

A part with a `landmark` gets a **site**: the spot its centrepiece will stand on, a level **pad** of the
landmark's `radius`, and (unless `"sight": false`) a **view lane** to the realm's **hub** landmark (the one
marked `"hub": true`, else the one nearest the centre). The sites are left empty; the builds are phase 4.

- **Siting.** `heart`: the part's middle (within a quarter of its radius). `high`: its proudest high ground
  (height over the land 60 blocks round, flat enough for the pad). `low`: calm flat ground near its middle,
  not a valley floor a river will take. `front`: flat ground on the side facing the hub. Every siting but
  the hub's also favours a spot the hub can see. Only dry, ordinary ground counts (no water, wind-cut rock,
  plateau wall or 3D carve), and the spot is chosen on the shaped ground before rivers, the same in any order
  (core/RealmSites).
- **Pads.** Level at the middle of the footprint's heights (as much cut as filled), easing into the land
  over 16 blocks; a valley cut past a pad is raised back to its level, a river through it keeps its channel.
- **Lanes.** From eye to eye, 14 blocks over each pad. Where the ground comes within 8 blocks of the line
  it is shaved down, so trees on what's left don't hide the view, easing back to the land over 40 blocks
  plus three times the cut (a saddle, not a slot). A hill needing more than 36 blocks off is a mountain:
  the lane is left blocked and the ground whole. Big trees and rock formations keep out of a pad and of a
  lane's 18-block core wherever the ground there is within 40 blocks of the line.

| Realm | Landmark sites (hub first) |
|---|---|
| Crownlands | castle (heart of the crown hill), temple (plateau, high), forge-hall (volcano, front), watch-hall (snow, high), oasis town (desert, low), ruined bridge (before the Sundered Pair); off the sightlines: blade in stone (forest), falls village (water), lantern village (hidden valley) |
| Ashen Reach | black spire (heart), gate fortress (the pass), forge cave (fire, front); sunken stones (marsh) |
| Glass Waste | buried city (low), three cliff refuges (on the mesas) |
| Fey Hollow | stone circle (court mound); barrow door (barrows) |

### Turning realms on

A `realms` block in the regions block's `themes`. Grand Atlas's overworld lists all four:

```json
"themes": {
  "list": ["grandatlas:frostlands", "grandatlas:sand_sea", "grandatlas:emerald_tropics"], "cell": 5000, "chance": 0.85,
  "realms": { "list": ["grandatlas:crownlands", "grandatlas:ashen_reach", "grandatlas:glass_waste", "grandatlas:fey_hollow"],
              "cell": 16000, "chance": 0.85, "flagship_share": 0.22 }
}
```

### A realm file

`data/<ns>/grandatlas/realm/<path>.json`, the datapack registry `grandatlas:realm`:

```json
{
  "flagship": false, "size": [3000, 6000], "weight": 1, "rotate": true,
  "steer": { "temperature": 0.9, "humidity": -0.9, "strength": 0.95 },
  "places": "", "region_density": 1, "terrain": "shape:ring",
  "parts": [
    { "id": "spire", "angle": 0, "dist": 0, "size": 0.1, "terrain": "shape:spire_knoll",
      "landmark": { "id": "black_spire", "radius": 16, "siting": "heart", "hub": true } },
    { "id": "gate", "angle": 180, "dist": 0.92, "size": 0.1, "wander": 0.3, "terrain": "shape:pass" }
  ]
}
```

A part: `id`, `angle` (none: anywhere), `dist`, `size`, `wander` (0..1), `count` (copies always wander),
`required` (default true), `steer`, `places`, `terrain`, `landmark` (`{ "id", "radius", "siting", "sight",
"hub" }`, above).

`/grandatlas realm here | list | sites | locate <realm>`: the realm where you stand with every part's place, the
realms within about 30 km, the landmark sites and view lanes of the realm here, the nearest of a kind. In code: `ThemeField.realms()` (`core/theme/RealmField`).

## Checks

- `gradlew checkCore`: themes are laid out the same in any order; outside every theme the climate equals
  the unthemed world's; inside it moves toward the theme's; an empty list gives the unthemed world.
- `gradlew themeProbe -Pargs="[seed=N] [half=20000] [png]"`: coverage, the biomes inside each theme, and a
  PNG of the climate with the themes' rims drawn on it.
- Realms in `gradlew checkCore`: the same layout in any order; every required part placed, none
  overlapping; no two realms touching; the Crownlands' plateau south of the castle; flagship share 10 to
  35%; outside every realm the climate is the themes-only world's; every part's landform or macro at its
  heart; rivers in a Crownlands and an Ashen Reach reach the sea with their water contained.
- `gradlew realmProbe -Pargs="[seed=N] [half=60000] [maps=3] [kind=crownlands] [noplain]"`: realm counts and
  flagship share, and for a few realms hillshaded biome and relief maps from the real core with every
  part marked, plus the same ground with realms off.


### Sculpts: overhangs (core/Sculpt)

The ground is a heightmap, so on its own it can't lean, undercut or narrow toward the top. A sculpt is a
3D carve a shape hands the core with each column it covers (`ColumnSample.sculpt()`): the column's height
stands at the top of the rock, and the sculpt only takes rock away under it, per block (in
`world/GrandCaves`, outside the 4x8x4 interpolation, as the river cut is). Nothing it leaves can float,
since the rock was there already. Pack trees and rock formations stay off sculpted columns, and so do
springs (a lava spring poured down the first cleft). With no realms no column has one, and worlds are
unchanged. First user: the twin peaks; the same hook can serve cliffs, plateau walls, gorges and crags.
