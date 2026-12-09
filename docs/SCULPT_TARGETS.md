# Where to use sculpts (core/Sculpt)

A list made on 2026-12-07, after the twin peaks. Nothing here is built yet.

## Why most places have no real overhangs

- **What does it now:** 3D roughness (`AtlasCore.uncutDensity`). It is random noise on the world's 4x8x4 grid, so it comes out blobby and rounded. Above the ground it can only take rock away.
- **It's turned off or kept light in many places:** tepui rims, lava, plateau faces (0.2), and most macros (0.25 to 0.5). Heavy roughness chewed rims and plugged cave mouths.
- **Only the hand-made carves give real overhangs today:** hoodoos, sinkhole and cenote bells, the grotto shelf, sea caves, arches, karst notches, the plateau lip (up to 5 blocks), and the twin peaks.

A sculpt is per block and designed, so it can make a roof, a shelf or an alcove exactly where the scene wants one, with nothing left floating.

## The general fix (recommended first)

**A cliff sculpt.** Every steep face (a slope over about 60 degrees and a drop of 25 blocks or more) gets these from one shared shape:

- undercuts along its rock strata
- alcoves at the foot
- now and then a roof jutting out

That fixes "overhangs everywhere" in one go. The ones below then add their own set pieces on top.

## Tier 1: big faces that are heightmap-only today

| Where | What a sculpt adds |
|---|---|
| Megarange crag country | Designed shelves, roofs and leaning towers, in place of the noise crags (the "aggressive ranges, only sometimes" wish). |
| Great Plateau walls | Deep tiered overhangs, roofs over the talus, an alcove behind each waterfall. |
| Canyon plateau and canyon walls | Cliff-dwelling alcoves, undercut outer bends, slot canyons that close at the top. |
| Rift valley walls | Undercut scarps, hanging ledges. |
| Tepui rims | Overhanging "lost world" cliffs. A sculpt can undercut the rim without chewing the flat top (roughness is 0 there now for that reason). |
| River gorges and waterfalls | A walk-behind hollow under every big fall, undercut outer banks, slot gorges. |
| Sea cliffs | A wave-cut notch along every cliff, not only at the coast features, and overhanging headlands. |

## Tier 2: macros

| Macro | What a sculpt adds |
|---|---|
| Monolith, Sky Pillar, Spires, Spire Crown | Necks, mushroom caps, leaning tops. |
| Horn, Coiled Peak | A summit hook that overhangs its face. |
| Elevated Mesa, Fault Block | Undercut scarps, caprock lips. |
| Shattered Plateau, Sundered Land | Crevasses that narrow toward the sky, like the twin peaks cleft. |
| Great Sinkhole | Bell walls, a giant cenote. |
| Crater, Basin | An overhung rim in places. |

## Tier 3: meso and micro sites

- **Tors:** stacked, perched boulders.
- **Erratics:** perched on a narrow pedestal.
- **Buttes:** a caprock that overhangs.
- **Crag towers:** undercut bases, notches.
- **Terrace falls and travertine:** lips that overhang the pools, a hollow behind each step.
- **Basalt columns:** an undercut foot.

## Realm shapes (T2)

- **Hidden valley:** an overhung way in, and walls that close over it.
- **Pass:** a gorge that narrows above you.
- **Mesa, spire knoll:** caprock and necks.
- **Crown hill:** cliffs under the castle.
- **Lake:** undercut shore cliffs.

## Rules learned on the twin peaks

- Keep pack trees and rocks off sculpted columns (`AtlasAssets.clear`).
- Keep springs out (`SpringFeatureMixin`).
- Give the bare rock a meadow or rock biome, or trees fill the gap.
- Only carve under the column's height, so nothing floats.
- Cost: none measurable on the twin peaks. A world-wide cliff sculpt needs a bench run.
