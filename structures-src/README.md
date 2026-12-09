# Structure sources

The user's own builds, as handed over on 2026-12-07 and 2026-12-08. They come from the Modrinth App profile `structs`, world `STRUCTURES (2)`, and are kept here exactly as built. The mod reads converted copies (below), never these.

| File | Size (x, y, z) | From | Notes |
|---|---|---|---|
| `bell.nbt` | 3, 4, 3 | structure block | oak bell post |
| `bellstone.nbt` | 3, 4, 3 | structure block | cobblestone bell post |
| `bigbell.nbt` | 11, 7, 5 | structure block | polished tuff and gold |
| `campfire.nbt` | 5, 5, 5 | structure block | campfire on a path patch |
| `crystalwell.nbt` | 9, 16, 9 | structure block | tuff and deepslate well with amethyst, copper chains and lantern |
| `pit.nbt` | 9, 7, 9 | structure block | cobblestone pit with a chest |
| `giant_bell.nbt` | 42, 53, 92 | exported from the world | a really big bell (sulfur, copper, sandstone, birch), too big for one structure block |
| `yapplinghome1.nbt`, `yapplinghomemapper.nbt` | 9, 6, 10 | structure block | Yappling houses: a home, a map maker's |
| `yapplinghomeshop.nbt` | 12, 6, 10 | structure block | Yappling shop |
| `yapplinghomefarm.nbt` | 9, 6, 17 | structure block | Yappling home with a cow pen |
| `yapplinghospital.nbt` | 22, 8, 19 | structure block | Yappling hospital with a garden court |
| `yapplingsmith.nbt` | 17, 18, 15 | structure block | Yappling smith (a cellar under the ground, the forge yard to the east) |
| `yapplingtower.nbt` | 13, 35, 13 | structure block | Yappling tower |
| `yingwall1`-`4.nbt` | 5, 9, 4 | structure block | village wall runs (both faces alike) |
| `yingconj1`, `2.nbt` | 3, 9, 3 | structure block | wall posts, joining walls on any side |
| `yinggate.nbt` | 5, 9, 12 | structure block | the wall's gate with its copper portcullis |

## How `giant_bell.nbt` was exported

- **Box:** the box between the two red wool markers, (-73, -41, -27) to (-32, 11, 64), corners included.
- **Removed:** the markers, and a leftover corner-mode structure block, are air in the file.
- **Kept:** every block (air too, as a structure block saves it), both chests with their contents, and the 2 armour stands with their gear (UUIDs removed, as a structure block does).
- **Tool:** a small reader and writer outside the repo (`%TEMP%\gadbg\st\Export.java`). Re-export the same way if the build changes.

## The Yappling village (in the mod)

The Yappling builds, the wall pieces and `giant_bell` make the Yappling village (`grandatlas:yappling_village`,
`core/village/YapplingPlan`): the giant bell in its ward with a ring road round it, one to three walled side
wards with gates between, houses along the roads. Jungles mostly, savannas and deserts a third as often.
Container loot is in `data/grandatlas/loot_table/chests/yappling/<build>_<chest|barrel|shelf>.json`; the
builds' own items are replaced as they are placed (empty shelves stay empty).

The mod's copies are in `mc1211/src/main/resources/data/grandatlas/structure/yappling/`, converted to 1.21.1 by
`tools/structures/To1211.java` (it checks every block and property against 1.21.1 and Vanilla Backport, and
fixes sign text and armour stands for 1.21.1). After changing a build, export it again and re-run it:

```
javac -d <scratch> tools/structures/Nbt.java tools/structures/To1211.java
java -cp <scratch> To1211 <minecraft_1.21.1_client.jar> <VanillaBackport jar> <in.nbt> <out.nbt> [maxY]
```

`giant_bell` was exported from y -43 (two layers under its red wool markers, for the path lamps and their
redstone; the ground blocks in those two layers are dropped) and is cut at y 43 (its top layers are empty).

## Version

- **Game version:** these are DataVersion 5023 (26.x), in the 26.x format: palette entries are `{id, properties}`.
- **Problem:** Grand Atlas's main version is 1.21.1 (DataVersion 3955), and the game can't load a structure saved by a newer version.
- **Blocks 1.21.1 doesn't have:**
  - `giant_bell`: `sulfur`, `polished_sulfur`, `sulfur_bricks`, and the sulfur brick stairs and slab (26.x), plus `weathered_copper_lantern` (1.21.9+).
  - `crystalwell`: the copper chains and copper lantern (1.21.9+).
- **Settled 2026-12-08:** Vanilla Backport is now a required dependency and has every one of these blocks, so no stand-ins are needed.
