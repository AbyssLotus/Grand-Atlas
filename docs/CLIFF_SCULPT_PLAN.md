# Cliff sculpt: plan

Drafted 2026-12-07. On hold (it waited on the realms, which were dropped on 2026-12-09; not yet picked up). The list it comes from is in docs/SCULPT_TARGETS.md.

## The goal

Every real rock face in the world gets overhangs of its own:

- undercuts along its rock layers
- the odd roof jutting out near the top
- alcoves at the foot

All of it is carved only below the ground's surface, so nothing can float.

## What I measured first

- **Steep faces are rare:** only 0.7% of land columns have a drop of 20 or more within 8 blocks, and 0.2% have 35 or more. They're mostly megarange and highlands, with a few monoliths, horns and volcanic spots.
- **What that means:**
  - The cliff sculpt makes the faces that exist look right, and costs almost nothing elsewhere.
  - Making the world feel full of cliffs is the tier 1 work: steeper faces in the megarange, canyons, tepuis and gorges.
- **Speed:** an uncached column costs about 0.3 ms, so the face search has to be cheap.

## How it works

1. **Find the face.** It runs in a new `core/CliffSculpt.java`, asked through `AtlasCore.cliff(x, z)` from both `density()` and `GrandCaves`.
   - It uses the cached columns, not `ColumnSample`, so sampling a column never has to sample its neighbours.
   - **Cheap first test:** the height difference to the columns 2 blocks away. Only columns that pass look further.
   - **Then:** it walks downhill 1 to 10 blocks and keeps those heights.
   - **A face** is a drop of 20 or more within 8 blocks.
2. **The rock layers.**
   - Bands 5 to 9 blocks thick, set by height and tilting slightly, so a layer runs the same along a whole face and around corners.
   - Every soft band weathers back 2 to 6 blocks. How deep varies slowly along the face, so a slot runs for 20 to 60 blocks and then pinches out.
3. **Roofs.**
   - Where a hard band sits on a soft one near the top, the soft one goes deepest (6 to 8 blocks), and the hard band juts out over it as a roof.
   - The top 3 blocks of a face are never cut, so the lip stays solid.
4. **Alcoves.**
   - About one per 60 blocks of face foot.
   - Each is a hollow 6 to 12 blocks deep and 5 to 9 tall, with an arched roof and a flat floor.
5. **The carve rule.** At height y, a block becomes air if it is no further from open air than that band's depth. Rock above a cut is always joined to the rock further in, so nothing floats.

## Where it stays out

- **Water:** near rivers, lakes and the sea (within 6 blocks), and below any water surface, so water stays contained.
- **Sand and loose ground:** dunes and beaches.
- **Lava ground:** volcanic channels and craters.
- **Things that have their own carving:**
  - set pieces
  - meso sites and micro features
  - plateau walls (they have their own lip)
  - coast features
  - the twin peaks' sculpt (core/TwinPeaks)
- **Under sea level.**

## The world side

- **Springs** stay out of cliff columns (same check as the twin peaks), so no lava pours out of an undercut.
- **Pack rocks** are not placed where the cut comes within 3 blocks of the top. Trees on top of a face stay.
- **Config switch** `cliffSculpts` (on by default). A server with an existing world can turn it off, so new chunks don't leave seams against old ones.

## Checks

- **Self-check, no floating rock:** a block-by-block check of sample faces that every solid block is joined to the ground.
- **Self-check, water:** containment and rivers unchanged.
- **Bench:** at most 5% slower per chunk. If it's slower, the cheap test gets stricter, for example only landforms that make faces.
- **Fingerprint:** it changes, which is expected. I'll record the new one, and with the switch off it should match the current one again.

## Showing it

1. **Cross-sections** from the real generator at 6 faces: megarange crags, highlands, a monolith, a horn, a cliff near a plateau, and a sea cliff.
2. **In-game shots** of the same places in a fresh river-test world.

Then the docs and changelog. It goes in with the unreleased Realms work on this branch; I won't bump the version on my own.
