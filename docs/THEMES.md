# Themes (1.21.1): reference

A **theme** is a large area, 3 to 6 km across, that the world leans one way inside so the whole area
feels like one piece. T1 (1.2.0) brings three environmental themes, approved in the Grand Atlas Themes
review (2026-12-05, `docs/proposals/themes_t1.html`):

| Theme | Settles where the world is already | Draws the climate toward | Its own places |
|---|---|---|---|
| Frostlands (`grandatlas:frostlands`) | cold (temperature under -0.1) | temperature -0.72 | ice spike fields, frozen ponds, snow hut camps (the vanilla igloo) |
| Sand Sea (`grandatlas:sand_sea`) | hot and dry | temperature 0.75, humidity -0.6 | oases, sunken ruins, caravan camps |
| Emerald Tropics (`grandatlas:emerald_tropics`) | hot and wet | temperature 0.72, humidity 0.62 | waterfall grottoes, bamboo groves, overgrown stepped shrines |

Storybook themes (realms with required sub-areas and landmarks, T2) and water themes (T3) come later on
the same layer.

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

## Checks

- `gradlew checkCore`: themes are laid out the same in any order; outside every theme the climate equals
  the unthemed world's; inside it moves toward the theme's; an empty list gives the unthemed world.
- `gradlew themeProbe -Pargs="[seed=N] [half=20000] [png]"`: coverage, the biomes inside each theme, and a
  PNG of the climate with the themes' rims drawn on it.
