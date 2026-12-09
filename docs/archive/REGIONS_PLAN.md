# Regions: the Grand Atlas plan

Regions sort the land into named areas that Grand Atlas shapes and dresses. They began as a request from
Floorbound (its floors, docs/FLOOR_API.md); **Floorbound was dropped on 2026-12-03** and regions became
Grand Atlas's own way to **decorate the world better**.

## Decisions (the user, 2026-12-03/04)

- Regions are **on by default** in new worlds, with a config switch (`[regions] enabled` in
  `config/grandatlas-common.toml`) to turn them off.
- The floor API stays (off unless a dimension uses it).
- They ship as **1.2.0**; Domus Mortus moves to 1.3.0.
- The first region types are the ten in the "Region Dressing" review page
  (https://claude.ai/artifact/9exSQdoXVkyiTEpXQjThoL, source docs/proposals/region_dressing.html):
  old campsite, woodcutter's clearing, fallen giant, **fairy circle** (renamed from mushroom ring),
  berry thicket, boulder scree, bone yard, overgrown ruin, beehive grove, flower meadow. All approved
  2026-12-04.
- Every design is approved in a review page before it is built.

## Phases

| Phase | What lands | Status |
|---|---|---|
| R1 | Region map, guarantees, fill, children, sockets, datapack registry, API, commands, PNG (floors) | Done 2026-12-03 |
| **D1** | Regions in ordinary (endless) worlds: a map per 1024-block area, built when first asked, the same in any order; a world-level `regions` block; the switch; API with world-wide ids; commands and PNG for any world | Done 2026-12-04 |
| D2 | Dressing: the piece system (15 piece types), clearings kept free of trees, the ten approved region types as data; Grand Atlas's overworld gets its `regions` block | Done 2026-12-04 |
| T1 | Environmental themes (Cold, a Sahara-style desert, Tropics): laid out from the seed alone, 3–6 km across, about half the world themed; steer climate, landforms and which detail regions appear | Next, after a review page |
| T2 | Storybook themes: required sub-areas and landmarks inside a theme (original designs only) | Later |
| T3 | Water themes (Caribbean-style archipelagos, reefs) | Later |
| D3 | Small ground shapes that serve the dressing (a hollow, a little ravine, a spire cluster, a stepped mound) | Later |
| D4 | Meso sites folded into regions | Later |

Each phase ends with screenshots for the user before the next one starts.

## How it works (as built)

- **Floors:** one map for the whole disc, built as the server starts.
- **Endless worlds:** `core/region/RegionWorld` builds the map of each 1024-block area the first time
  anything asks (about 50 ms in game). Every region keeps 32 blocks inside its area, so an area never
  needs its neighbours, and its map depends only on the world seed, the spec and its own land. Open sea
  is not land for a region; an area that is mostly sea gets fewer regions (guarantees are per area and
  simply go without there; on a floor a guarantee always appears, by closest fit if need be).
- Regions place nothing until D2: worlds generate exactly as before (runGenBench fingerprint
  `586d31957d544d58`).

Reference: docs/REGIONS.md.
