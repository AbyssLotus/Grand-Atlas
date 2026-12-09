# Structure sources

The user's own builds, as handed over on 2026-12-07. They come from the Modrinth App profile `structs`, world `STRUCTURES (2)`, and are kept here exactly as built. Nothing in the mod reads these yet.

| File | Size (x, y, z) | From | Notes |
|---|---|---|---|
| `bell.nbt` | 3, 4, 3 | structure block | oak bell post |
| `bellstone.nbt` | 3, 4, 3 | structure block | cobblestone bell post |
| `bigbell.nbt` | 11, 7, 5 | structure block | polished tuff and gold |
| `campfire.nbt` | 5, 5, 5 | structure block | campfire on a path patch |
| `crystalwell.nbt` | 9, 16, 9 | structure block | tuff and deepslate well with amethyst, copper chains and lantern |
| `pit.nbt` | 9, 7, 9 | structure block | cobblestone pit with a chest |
| `giant_bell.nbt` | 42, 53, 92 | exported from the world | a really big bell (sulfur, copper, sandstone, birch), too big for one structure block |

## How `giant_bell.nbt` was exported

- **Box:** the box between the two red wool markers, (-73, -41, -27) to (-32, 11, 64), corners included.
- **Removed:** the markers, and a leftover corner-mode structure block, are air in the file.
- **Kept:** every block (air too, as a structure block saves it), both chests with their contents, and the 2 armour stands with their gear (UUIDs removed, as a structure block does).
- **Tool:** a small reader and writer outside the repo (`%TEMP%\gadbg\st\Export.java`). Re-export the same way if the build changes.

## Version

- **Game version:** these are DataVersion 5023 (26.x), in the 26.x format: palette entries are `{id, properties}`.
- **Problem:** Grand Atlas's main version is 1.21.1 (DataVersion 3955), and the game can't load a structure saved by a newer version.
- **Blocks 1.21.1 doesn't have:**
  - `giant_bell`: `sulfur`, `polished_sulfur`, `sulfur_bricks`, and the sulfur brick stairs and slab (26.x), plus `weathered_copper_lantern` (1.21.9+).
  - `crystalwell`: the copper chains and copper lantern (1.21.9+).
- **What's needed:** each needs a stand-in block, chosen by the user, and a conversion to the 1.21.1 format before the mod can place it.
