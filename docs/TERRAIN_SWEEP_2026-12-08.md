# Terrain sweep, 2026-12-08: odd spots for your review

Dev seed (core seed -2953816398943392853, world seed 2108563594): the same as the river-test world.
Every coordinate below is `x y z` on that seed. Nothing here has been changed yet: each item is
waiting on your yes or no.

## How it was checked (data, no screenshots)

1. **Height field, offline:** 1,002,001 samples, every 48 blocks over 48 x 48 km (438,799 on land).
   Each sample is compared with its four neighbours, looking for sheer drops, one-column spikes and pits,
   sharp creases, water with no bank, and big jumps where one landform meets another.
2. **Cause of every sheer drop:** each drop of 12 or more blocks was re-run through the river carve
   step by step and sorted by what made it.
3. **Real blocks, server run:** 72 windows of 7 x 7 chunks across the map, generated to the
   features stage, plus 8 windows on the worst spots from step 1. Only the inner chunks were read
   (460,800 columns). Checked: sheer walls, spikes and pits in the actual ground, floating terrain,
   water and lava with air under or beside them, floating trees, trees buried under terrain, and
   assets overlapping structures. Ground matched the offline core on 91% of columns (within 3 blocks).
4. **Asset placement:** all 8,377 rock formations and god trees within +-12 km, judged as the game
   judges them, then checked for overlaps with each other, with set pieces and meso sites, and with water.

New tools: `gradlew :mc1211:runTerrainSweep` (`debug/TerrainSweep`, its own folder `run-sweep/`)
and `AtlasAssets.placedIn`, so this can be re-run after fixes and the counts compared.

---

## A. Real bugs (I recommend fixing all of these)

### A1. Bank-guard walls: the main source of sheer walls in random places
**Found:** 123 drops of 12 to 240 blocks between neighbouring columns in the offline sweep. In real
blocks they show up as the 277 and 288-block walls below, plus the spikes in pond country and rivers.

**Cause:** in `Drainage.carve`, when a column is dry, every river or lake within reach holds its bank
up, so another body's valley can't cut under its water (`guard`, HOLD 1.5, GUARD_SLOPE 1.0). The guard
stops the moment the column gets another body's water (`settle()` returns first). So where a high
stream or pool lies right beside a deeper fjord or river, the ground is held at the stream's level up
to the last dry column, then drops straight to the other body's water.

The same mechanism makes one-column pillars inside rivers. The river's ragged edge leaves one column
dry, a nearby tributary's guard lifts it, and you get a 12 to 17-block spike standing in the water.

| Where | What |
|---|---|
| `9657 338 17703` | 277-block wall straight out of a fjord (Megarange peak above it) |
| `-5690 350 -21190` | 288-block wall into a fjord (Megarange) |
| `-5664 381 -21208` | 319-block wall, Megarange cirque into the same fjord |
| `-9902 185 -23411` | 125-block wall into a fjord, in *Lowlands plains* |
| `-14600 88 -22927` | pond country: 94 one-column spikes, 18-block walls round river pools |
| `-18250 90 -16660` | a 15-block pillar of swamp standing alone in a river |

**Proposed fix:** a guarded bank may stand over another body's cut by only as much as a slope down to
that body's water allows. Where the drop is too big, the high stream ends in a fall over the edge
instead of a wall. The ragged-edge spikes come out with this too. This is the biggest fix and it
touches the river network, so I'd do it on its own and re-run both sweeps.

### A2. Fjord walls cut off at the edge of the river search
**Found:** 17 drops, e.g. `-20784 745 -8975` (a 127-block step on a peak), `1632 239 -2735`, `-7008 152 -6000`.

**Cause:** a fjord wall leans back further the taller the land: up to about 350 blocks out from the
water on 700-block peaks. `Drainage.carve` only looks at river nodes within 3 cells (128 blocks
each), so past that the fjord's carve simply stops and the wall ends in a step.

**Proposed fix:** cap a fjord wall's lean so it always fits inside the searched range (fading to
nothing by then), or search one more ring of nodes for fjord edges only.

### A3. Rock formations and god trees overlap each other
**Found:** 1,765 overlapping pairs among 8,377 assets (about 1 in 5 overlaps another).

| Overlap | Pairs | Worst |
|---|---|---|
| outcrop x outcrop | 339 | `-8897 80 -9354` (103 blocks of overlap) |
| fin x fin | 182 | `-1290 143 3361` |
| spire x outcrop (both ways) | 236 | `10004 102 -540`, `-8472 94 -5814` |
| spire x spire | 96 | `-3877 117 -11614` |
| outcrop / spire / fin x god tree | about 100 | `-5539 108 -10941` (outcrop through a god tree) |
| arch x outcrop (both ways) | 76 | `10278 134 1535` |

**Cause:** each kind is placed from its own grid in `AtlasAssets.place`, with nothing shared between
them. Same-kind overlaps happen because the anchor lands anywhere in its cell, so two cells' assets
can sit side by side. A formation also replaces tree trunks (`put` counts logs as ground), so a tree
under a rock is left cut.

**Proposed fix:** one claim map per area. Landmarks (god trees, arches) claim first, then the big
formations, and anything whose body would overlap a claimed footprint is skipped. The anchors stay
fixed, so every chunk agrees without needing a shared state.

### A4. Formations built into set pieces and meso sites
**Found:** 486 into set pieces (267 outcrops; worst `-9762 103 -9493`, `-10040 128 -9139` arch,
`3553 190 2836` god tree) and 126 into meso sites (`11682 214 -2248` outcrop, `1378 88 10698` spire).

**Cause:** `clear()` checks only the anchor's own column, and of set pieces only the god tree and the
well. The rest of the footprint isn't checked.

**Proposed fix:** check the footprint against `setPieces().crowds(...)` and sample it for sites, as
the overlap check above does.

### A5. Floating rock outside crag country
**Found:** in real blocks, loose stone on Megarange slopes (`1716 394 8765`, up to 21 blocks,
`12243 245 8706`), and red sandstone and terracotta in the Rock Desert's wind-carved rock (`3675 260 -17070`, up to 25 blocks).

**Cause:** the 3D overhangs and undercuts can cut pieces loose, and `FloaterCleanup` only runs where
roughness is over 1 (crag country).

**Proposed fix:** run the cleanup wherever any 3D carving is on: roughness over 0, sculpt, and
wind-carved rock.

### A6. One-column slots in the Rock Desert
**Found:** 47 one-column pits up to 104 deep, e.g. `3675 162 -17069`, `3640 264 -17082`. These are
1-wide gaps between two wind-carved rocks, the sand floor 100 blocks down.

**Proposed fix:** where two rocks' outlines come within 2 blocks of each other, merge them (or keep them
at least about 4 apart).

---

## B. Probably worth fixing (your call)

### B1. Sea and fjord water touching open caves
Water with air beside or under it, which pours into the cave once the chunk loads: `-8756 47 -5248`
(292 blocks, a sea cave), `8755 45 -8768` (118), `-8776 52 8708` (113), and under a fjord at
`9629 29 17732` (58). Some of this may be wanted (sea caves you can swim into). The question is
whether caves opening under the sea should be sealed with stone or left to flood when loaded.

### B2. Buried logs and floating trees on one swamp coast
233 logs under the ground's top and 16 floating trees, mostly in one window: Ocean/COAST swamp at
`-8714 36 -5274`, with the ground at 89 and logs down at 36. I haven't confirmed what these are
(cave set piece roots, a structure, or trees put on a surface that later moved). Worth one look, or
I can read that window's blocks to find out before you go.

### B3. The old self-check failure
"River water contained in Ashen Reach": river-to-river steps in that realm. It was there before this
sweep; it probably shares the cause of A1.

---

## C. Looks intended (flagged only so you can overrule)

| What | Count | Example | Why I think it's fine |
|---|---|---|---|
| Canyon walls | about 330 | `-16416 242 -21888` | Canyon Plateau's own walls, 12 to 30 per block |
| Sea cliffs | about 300 | `-1680 124 1872` | coast cliffs up to about 70 |
| Misty needles | about 40 | `-23519 507 -6720` | 232-block needle sides |
| Tepui faces | 10 | `14832 232 -5856` | tepui summits stand sheer by design |
| Wind-carved rock sides | about 800 blocks of wall | `3688 289 -17057` | sheer rock towers (but see A5 and A6) |
| Megarange peaks 12 to 21 per block | about 100 | `-4272 930 -22895` | high, aggressive ranges |
| Sundered Land rims | about 700 blocks of wall | `-22399 183 -22605` | the chasm macro |
| Crag towers, hoodoos, cenotes | about 30 | `12336 413 -2880` | meso sites built to be sheer |

**Left out as false alarms:** floating ice (sea ice floes), coral blocks floating 1 to 3 blocks over a
warm reef (vanilla's coral feature on a ridged sea floor; about 1,600 blocks in one window at
`12253 46 -8775`, which you could still call ugly), and spruce planks or stone bricks just over the
sea (shipwreck masts and ocean ruins).

**Not found anywhere:** asset footprints running into structures in the 72 windows (0), lava leaking
at the surface (0), bad heights (NaN or past the world's limits) (0).

---

## Suggested order
1. A1 bank-guard walls (largest visible effect: walls, river spikes, pond country)
2. A3 + A4 asset claim map (overlaps and set-piece crowding together)
3. A5 floater cleanup everywhere, A6 rock slots
4. A2 fjord wall reach
5. B items as you decide

Each fix gets the two sweeps re-run, with before and after counts.

---

## Fixes applied (same day, A1 to A6)

Approved: "All A items, in order". Measured with the same two sweeps, before and after, on the same seed.

| Check | Before | After |
|---|---|---|
| **Offline, 1M samples over 48 km** | | |
| sheer drops (12+ between neighbours) | 1,523 | 1,425 |
| ...of those, bank-guard walls into water | 87 | 6 |
| ...bank-guard walls on dry ground | 36 | 27 (mostly waterfall bowl rims, intended) |
| ...carve stops dead | 17 | 7 |
| hanging water edges | 53 | 50 |
| creases | 362 | 345 |
| **Dense check round every sheer spot (1.66M columns)** | | |
| walls of 40+ blocks | 20,658 | 16,221 |
| hanging water faces (3+) | 463 | 232 |
| **Real blocks, 72 windows (460,800 columns)** | | |
| sheer walls (12+ in one block) | 4,395 | 2,314 |
| ...of 100+ blocks | 958 | 168 |
| one-column spikes | 226 | 161 |
| floating rock and soil (not coral, ice or wrecks) | 145 | 47, then the Rock Desert's cleared too (below) |
| asset overlaps | 1,765 | 0 |
| assets into set pieces / meso sites | 486 / 126 | 0 / 0 |
| assets sliced at a bank | 8 | 3 |
| trees buried under terrain | 233 | 164 |
| Rock Desert one-column shafts of 40+ | 15 | 1 |

What changed:
- **A1** `Drainage.carve`: a guarded bank may stand over a lower river's, fjord's or waterfall pool's water by at
  most a 3:1 slope up from that water's edge (`CAP_SLOPE`, each body now reports `cEdge`, its distance to
  its water). A river's bank holds an upper pool's level falling away from each lip (no more step at every
  fall), and a free fall's face keeps its banks guarded. Walls at `9657 17703` and `-5704 -21200` are gone.
- **A2** fjord walls lean back at most to `FJORD_REACH` (220) from the course; river valleys are searched as
  far as their skew can draw them out (`SKEW` 1.3). No measurable speed cost (dense check 23.2 s against 23.7).
- **A3 + A4** `AtlasAssets`: one claim map. Each big asset's cell is judged from the core alone (dry, not too
  steep, body clear of set pieces and meso sites), then given way if an asset that claims first has its body
  within reach: god trees, Silverwood giants, arches, rings, pillars, spires, outcrops, fins, spike fields,
  and of one kind the lower hash. Trees stay out of rock bodies. `/grandatlas locate` and place names use
  the same rule. **This leaves 23% fewer formations** (8,377 to 6,433 within 12 km: outcrops 3,405 to 2,590,
  fins 1,519 to 1,108, spike fields 1,324 to 921, spires 1,458 to 1,234, god trees 173 to 144, arches 479 to 421).
  If that's too sparse, the layers' cells can be tightened to win some back.
- **A5** `FloaterCleanup` runs wherever the ground is shaped in 3D (roughness over 0.3, wind-carved rock,
  sculpts), not only roughness over 1; a loose piece touching the chunk's side is judged over the 3 x 3
  chunks round it; it reaches down to a tall rock's foot. Sky Isles' chunks and ice are left alone.
- **A6** `Rocks`: a slot canyon's wall measures its depth into the rock from the slot's floor, not the top
  of the wall, so the wind's carving no longer eats wall columns whole. The block-level check on the Rock
  Desert's windows: pits 190 to 28.

Still open, for your call:
- 7 dead-stop steps where a river's nearest stretch flips across a waterfall or a fjord's walls meet at a
  bend (`-7008 152 -6000` 39 blocks, `3456 176 14640` 72, `18336 402 96` 64).
- One lava pool now open on the lowered fjord slope at `-5721 153 -21202`.
- New false alarm to ignore: a Sky Isle at `1729 436 1761` reads as a 21,000-block floater.
- The B items above are unchanged.
