package com.seaweed.grandatlas.world.region.dress;

import static com.seaweed.grandatlas.world.region.dress.Pieces.noise;
import static com.seaweed.grandatlas.world.region.dress.Pieces.num;
import static com.seaweed.grandatlas.world.region.dress.Pieces.range;
import static com.seaweed.grandatlas.world.region.dress.Pieces.roll;
import static com.seaweed.grandatlas.world.region.dress.Pieces.rollD;
import static com.seaweed.grandatlas.world.region.dress.Pieces.str;
import static com.seaweed.grandatlas.world.region.dress.Pieces.strs;

import com.google.gson.JsonObject;
import com.seaweed.grandatlas.core.noise.GradientNoise;
import java.util.List;
import java.util.SplittableRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BambooLeaves;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.IglooPieces;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;

/**
 * The pieces of the T1 theme places (docs/THEMES.md; approved in the Grand Atlas Themes review,
 * 2026-12-05): ice spikes wide at the base and sharp at the tip, ponds (frozen or open), Minecraft's own
 * igloo with something outside, oasis palms, a half-buried sandstone ruin, caravan awnings, a waterfall
 * grotto, very irregular bamboo groves and an overgrown stepped shrine. As in {@link Pieces}, everything
 * a piece decides comes from the region's seed (and the planned ground), never from the chunk.
 */
final class ThemePieces {
    private ThemePieces() {}

    static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    /** A unit in [0, 1) for a column, from the region's seed and a salt. */
    static double hash01(DressCtx c, long salt, int x, int z) {
        return (GradientNoise.hash(c.region.seed() ^ salt, x, z) >>> 11) * 0x1.0p-53;
    }

    /** Local (u along, v across) turned by {@code k} quarter turns, as world offsets. */
    static int[] turn(int k, int u, int v) {
        return switch (k & 3) {
            case 0 -> new int[] {u, v};
            case 1 -> new int[] {-v, u};
            case 2 -> new int[] {-u, -v};
            default -> new int[] {v, -u};
        };
    }

    static Direction facing(int dx, int dz) {
        return Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
    }

    // ---------- Frostlands

    /**
     * Packed-ice spikes, each tapering from a wide base (up to 7 blocks across on the tallest) to a one-block
     * tip, blue ice at the heart of the big ones; some fields lean one way, as if the wind made them (the
     * user: "make them wider at the base so they all look like spikes and not just pillars").
     */
    static final class IceSpikes implements Pieces.Piece {
        final double[] count, height;
        final double within, lean;

        IceSpikes(JsonObject o) {
            count = range(o, "count", 6, 10);
            height = range(o, "height", 4, 16);
            within = num(o, "within", 0.75);
            lean = num(o, "lean_chance", 0.35);
        }

        public void place(DressCtx c, int index) {
            SplittableRandom r = c.rng(index);
            int n = roll(r, count);
            double dir = r.nextDouble() * Math.PI * 2;
            boolean leans = r.nextDouble() < lean;
            BlockState packed = Blocks.PACKED_ICE.defaultBlockState(), blue = Blocks.BLUE_ICE.defaultBlockState();
            for (int i = 0; i < n; i++) {
                int[] p = c.scatter(r, within);
                // The first is the field's tallest; the rest anything in the range.
                int h = i == 0 ? (int) Math.round(height[1] - r.nextDouble() * 2) : roll(r, height);
                double r0 = (h >= 13 ? 3.0 : h >= 9 ? 2.2 : h >= 6 ? 1.5 : 0.9) + r.nextDouble() * 0.4;
                if (!c.inChunk(p[0], p[1]) || !c.dry(p[0], p[1])) continue;
                int y0 = c.ground(p[0], p[1]);
                for (int k = 1; k <= h; k++) {
                    double rad = r0 * Math.pow(1 - (k - 1.0) / h, 1.3) + 0.35;
                    double shift = leans ? Math.pow((double) k / h, 2) * h * 0.18 : 0;
                    double cx = p[0] + Math.cos(dir) * shift, cz = p[1] + Math.sin(dir) * shift;
                    int R = (int) Math.ceil(rad) + 1;
                    for (int a = -R; a <= R; a++) for (int b = -R; b <= R; b++) {
                        int x = (int) Math.floor(cx) + a, z = (int) Math.floor(cz) + b;
                        double d = Math.hypot(x + 0.5 - (cx + 0.5), z + 0.5 - (cz + 0.5));
                        if (d > rad) continue;
                        boolean heart = h > 9 && d < 0.75 && k > 2 && k < h - 2;
                        c.set(x, y0 + k, z, heart ? blue : packed);
                        if (k == 1) c.support(x, y0 + 1, z, packed, 4);
                    }
                }
            }
        }
    }

    /**
     * A pond in a shallow basin: water to {@code depth} at its middle, shallowing to the rim, its level the
     * lowest planned ground round its rim (the same from every chunk), its banks built up where the ground
     * dips under that level, so no water stands loose. Frozen over with a hole or two when {@code ice}.
     */
    static final class Pond implements Pieces.Piece {
        final double size, depth;
        final boolean ice;
        final double[] holes;
        final String bottom, shore;

        Pond(JsonObject o) {
            size = num(o, "size", 0.55);
            depth = num(o, "depth", 3);
            ice = o.has("ice") && o.get("ice").getAsBoolean();
            holes = range(o, "holes", 1, 2);
            bottom = str(o, "bottom", "minecraft:sand");
            shore = str(o, "shore", "minecraft:grass_block");
        }

        double edge(DressCtx c, int index, int x, int z) {
            return size * (1 + 0.3 * (noise(c.region.seed() ^ (0xB0D0L + index), x, z, 5) - 0.5));
        }

        boolean in(DressCtx c, int index, int x, int z) {
            return c.region.inside(x + 0.5, z + 0.5) < edge(c, index, x, z);
        }

        public void place(DressCtx c, int index) {
            // Skip chunks the pond can't reach.
            double reach = c.region.reach() * size * 1.3 + 2;
            if (c.region.x() + reach < c.x0 || c.region.x() - reach > c.x0 + 16 || c.region.z() + reach < c.z0 || c.region.z() - reach > c.z0 + 16) return;
            int level = Integer.MAX_VALUE;
            for (int k = 0; k < 24; k++) {
                int[] p = c.point(k * Math.PI * 2 / 24, size * 1.05);
                level = Math.min(level, c.planned(p[0], p[1]));
            }
            SplittableRandom r = c.rng(index);
            int nh = roll(r, holes);
            int[][] hole = new int[nh][];
            for (int i = 0; i < nh; i++) hole[i] = c.scatter(r, size * 0.55);
            BlockState water = Blocks.WATER.defaultBlockState(), iceB = Blocks.ICE.defaultBlockState(), bot = c.block(bottom),
                    sh = c.block(shore), dirt = Blocks.DIRT.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
            for (int dz = 0; dz < 16; dz++) for (int dx = 0; dx < 16; dx++) {
                int x = c.x0 + dx, z = c.z0 + dz;
                double inside = c.region.inside(x + 0.5, z + 0.5), e = edge(c, index, x, z);
                if (inside >= e) continue;
                int d = Math.max(1, (int) Math.round(depth * Math.pow(1 - inside / e, 0.6)));
                int g = c.ground(x, z);
                for (int y = level + 1; y <= Math.max(g, level) + 2; y++) {
                    BlockState here = c.get(x, y, z);
                    if (y <= g || here.canBeReplaced()) c.set(x, y, z, air);
                }
                for (int y = g + 1; y < level - d; y++) c.set(x, y, z, bot);
                c.set(x, level - d, z, bot);
                if (c.get(x, level - d - 1, z).isAir()) c.set(x, level - d - 1, z, bot);
                boolean open = false;
                for (int[] h : hole) open |= Math.abs(h[0] - x) + Math.abs(h[1] - z) <= 1;
                for (int y = level - d + 1; y <= level; y++) c.set(x, y, z, ice && y == level && !open ? iceB : water);
                // Banks: where a neighbour outside the pond is lower than the water, build it up.
                for (Direction s : SIDES) {
                    int nx = x + s.getStepX(), nz = z + s.getStepZ();
                    if (in(c, index, nx, nz)) continue;
                    int ng = c.ground(nx, nz);
                    for (int y = ng + 1; y <= level; y++) c.set(nx, y, nz, y == level ? sh : dirt);
                }
            }
        }
    }

    /**
     * Minecraft's own igloo, placed exactly as vanilla builds it (its pieces, its hidden basement half the
     * time), at the region's centre; with {@code extras} chance something outside: a cold campfire with a log
     * seat, a woodpile, a fishing hole in a frozen puddle, or a sled with a barrel and a chest (the user:
     * "just re-use the minecraft igloo with a chance for something extra outside").
     */
    static final class Igloo implements Pieces.Piece {
        final double extras, second;

        Igloo(JsonObject o) {
            extras = num(o, "extras", 0.6);
            second = num(o, "second", 0.12);
        }

        public void place(DressCtx c, int index) {
            int ax = (int) Math.floor(c.region.x()), az = (int) Math.floor(c.region.z());
            if (!c.inChunk(ax, az) || !c.dry(ax, az)) return;
            SplittableRandom r = c.rng(index);
            Rotation rot = Rotation.values()[r.nextInt(4)];
            long seed = r.nextLong();
            var server = c.level.getLevel();
            StructurePiecesBuilder pieces = new StructurePiecesBuilder();
            // The igloo turns about its pivot (3, 5) in the template: put that on the centre.
            IglooPieces.addPieces(server.getStructureManager(), new BlockPos(ax - 3, IglooPieces.GENERATION_HEIGHT, az - 5), rot, pieces,
                    RandomSource.create(seed));
            BoundingBox box = new BoundingBox(c.x0 - 16, c.level.getMinBuildHeight(), c.z0 - 16, c.x0 + 31, c.level.getMaxBuildHeight() - 1, c.z0 + 31);
            ChunkPos cp = new ChunkPos(ax >> 4, az >> 4);
            RandomSource pr = RandomSource.create(seed ^ 0x1C100L);
            for (StructurePiece p : pieces.build().pieces()) {
                p.postProcess(c.level, server.structureManager(), c.generator, pr, box, cp, new BlockPos(ax, IglooPieces.GENERATION_HEIGHT, az));
            }
            if (r.nextDouble() < extras) {
                int first = r.nextInt(4);
                double angle = r.nextDouble() * Math.PI * 2;
                extra(c, r, first, angle, ax, az);
                if (r.nextDouble() < second) extra(c, r, (first + 1 + r.nextInt(3)) % 4, angle + Math.PI * (0.6 + r.nextDouble() * 0.8), ax, az);
            }
        }

        private void extra(DressCtx c, SplittableRandom r, int kind, double angle, int ax, int az) {
            double dist = 7 + r.nextDouble() * 2;
            int x = ax + (int) Math.round(Math.cos(angle) * dist), z = az + (int) Math.round(Math.sin(angle) * dist);
            if (!c.dry(x, z)) return;
            int y = c.ground(x, z);
            BlockState log = c.block("minecraft:spruce_log");
            switch (kind) {
                case 0 -> { // a cold campfire and a log to sit on
                    c.place(x, y + 1, z, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
                    boolean alongX = r.nextBoolean();
                    for (int k = -1; k <= 1; k++) {
                        int sx = x + (alongX ? k : 0) + (alongX ? 0 : 2), sz = z + (alongX ? 2 : 0) + (alongX ? 0 : k);
                        if (c.dry(sx, sz)) c.place(sx, c.ground(sx, sz) + 1, sz, Pieces.axis(log, alongX));
                    }
                }
                case 1 -> { // a woodpile
                    boolean alongX = r.nextBoolean();
                    for (int w = 0; w < 2; w++) for (int l = 0; l < 3; l++) {
                        int px = x + (alongX ? l : w), pz = z + (alongX ? w : l);
                        if (!c.dry(px, pz)) continue;
                        int py = c.ground(px, pz);
                        for (int h = 1; h <= (w == 0 ? 2 : 1); h++) c.place(px, py + h, pz, Pieces.axis(log, alongX));
                    }
                }
                case 2 -> { // a fishing hole in a frozen puddle, a barrel beside it
                    for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                        int px = x + a, pz = z + b;
                        c.set(px, y, pz, a == 0 && b == 0 ? Blocks.WATER.defaultBlockState() : Blocks.ICE.defaultBlockState());
                        c.set(px, y - 1, pz, a == 0 && b == 0 ? Blocks.WATER.defaultBlockState() : Blocks.DIRT.defaultBlockState());
                        c.set(px, y - 2, pz, Blocks.GRAVEL.defaultBlockState());
                        if (c.get(px, y + 1, pz).canBeReplaced()) c.set(px, y + 1, pz, Blocks.AIR.defaultBlockState());
                    }
                    for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) {
                        if (Math.max(Math.abs(a), Math.abs(b)) != 2) continue;
                        int px = x + a, pz = z + b;
                        if (c.ground(px, pz) < y) c.set(px, y, pz, Blocks.SNOW_BLOCK.defaultBlockState());
                    }
                    c.place(x + 2, c.ground(x + 2, z) + 1, z, Blocks.BARREL.defaultBlockState());
                }
                default -> { // a sled: spruce slabs on runners, a barrel and a chest of supplies
                    boolean alongX = r.nextBoolean();
                    BlockState slab = c.block("minecraft:spruce_slab");
                    for (int l = 0; l < 3; l++) for (int w = 0; w < 2; w++) {
                        int px = x + (alongX ? l : w), pz = z + (alongX ? w : l);
                        c.place(px, c.ground(px, pz) + 1, pz, slab);
                    }
                    int bx = x + (alongX ? 1 : 0), bz = z + (alongX ? 0 : 1);
                    c.set(bx, c.ground(bx, bz) + 1, bz, Blocks.BARREL.defaultBlockState());
                    int cx = x + (alongX ? 2 : 1), cz = z + (alongX ? 1 : 2);
                    int cy = c.ground(cx, cz) + 1;
                    c.set(cx, cy, cz, Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, alongX ? Direction.SOUTH : Direction.EAST));
                    BlockEntity be = c.level.getBlockEntity(new BlockPos(cx, cy, cz));
                    if (be instanceof RandomizableContainerBlockEntity chest) chest.setLootTable(BuiltInLootTables.IGLOO_CHEST, r.nextLong());
                }
            }
        }
    }

    // ---------- Sand Sea

    /** Palms by the water, each trunk leaning out from the middle, with drooping fronds. */
    static final class Palms implements Pieces.Piece {
        final double[] count, ring, height;
        final String log, leaves;

        Palms(JsonObject o) {
            count = range(o, "count", 3, 5);
            ring = range(o, "ring", 0.5, 0.8);
            height = range(o, "height", 5, 8);
            log = str(o, "log", "minecraft:jungle_log");
            leaves = str(o, "leaves", "minecraft:jungle_leaves[persistent=true]");
        }

        public void place(DressCtx c, int index) {
            SplittableRandom r = c.rng(index);
            int n = roll(r, count);
            double start = r.nextDouble() * Math.PI * 2;
            BlockState lg = c.block(log), lf = c.block(leaves);
            for (int i = 0; i < n; i++) {
                double a = start + i * Math.PI * 2 / n + (r.nextDouble() - 0.5) * 0.7;
                int[] p = c.point(a, rollD(r, ring));
                int h = roll(r, height);
                if (!c.inChunk(p[0], p[1]) || !c.dry(p[0], p[1])) continue;
                double ox = p[0] - c.region.x(), oz = p[1] - c.region.z(), ol = Math.max(1e-6, Math.hypot(ox, oz));
                int sx = (int) Math.round(ox / ol), sz = (int) Math.round(oz / ol);
                int y0 = c.ground(p[0], p[1]), x = p[0], z = p[1], bend = (int) Math.round(h * 0.6);
                for (int k = 1; k <= h; k++) {
                    if (k == bend) {
                        x += sx;
                        z += sz;
                    }
                    c.set(x, y0 + k, z, lg);
                }
                int ty = y0 + h + 1;
                c.place(x, ty, z, lf);
                for (Direction d : SIDES) {
                    for (int k = 1; k <= 3; k++) c.place(x + d.getStepX() * k, ty - (k == 3 ? 1 : 0), z + d.getStepZ() * k, lf);
                    c.place(x + d.getStepX() * 3, ty - 2, z + d.getStepZ() * 3, lf);
                }
                for (int a2 = -1; a2 <= 1; a2 += 2) for (int b2 = -1; b2 <= 1; b2 += 2) {
                    c.place(x + a2, ty, z + b2, lf);
                    c.place(x + 2 * a2, ty - 1, z + 2 * b2, lf);
                }
            }
        }
    }

    /**
     * A ruin half drowned in the dunes: a broken colonnade, a wall with an arch, and steps leading down into
     * the sand beyond it (all of the local stone: red in badlands).
     */
    static final class SandRuin implements Pieces.Piece {
        final double[] pillars, pillarHeight;

        SandRuin(JsonObject o) {
            pillars = range(o, "pillars", 4, 6);
            pillarHeight = range(o, "pillar_height", 2, 6);
        }

        public void place(DressCtx c, int index) {
            int ax = (int) Math.floor(c.region.x()), az = (int) Math.floor(c.region.z());
            if (!c.inChunk(ax, az) || !c.dry(ax, az)) return;
            SplittableRandom r = c.rng(index);
            int k = r.nextInt(4);
            BlockState ss = c.block("$sandstone"), cut = c.block("$cut_sandstone"), chis = c.block("$chiseled_sandstone"),
                    air = Blocks.AIR.defaultBlockState();
            int base = c.ground(ax, az);
            // The colonnade: two rows across the front.
            int n = roll(r, pillars);
            for (int i = 0; i < n; i++) {
                int u = (i % 2 == 0 ? -5 : 5), v = -5 + (i / 2) * 4;
                int[] o = turn(k, u, v);
                int x = ax + o[0], z = az + o[1];
                int h = roll(r, pillarHeight);
                if (!c.dry(x, z)) continue;
                int g = c.ground(x, z);
                for (int y = 1; y <= h; y++) c.set(x, g + y, z, y == h && h > 4 ? chis : cut);
                c.support(x, g + 1, z, ss, 4);
            }
            // The wall with its arch, sunk a block into the sand.
            for (int u = -3; u <= 3; u++) {
                for (int y = 0; y <= 4; y++) {
                    if (Math.abs(u) <= 1 && y >= 0 && y <= 2) continue;
                    if (Math.abs(u) == 3 && y == 4 && r.nextBoolean()) continue; // crumbled ends
                    int[] o = turn(k, u, 3);
                    c.set(ax + o[0], base + y, az + o[1], y == 4 ? chis : ss);
                }
                int[] o = turn(k, u, 3);
                c.support(ax + o[0], base, az + o[1], ss, 4);
            }
            // Steps down into the sand through the arch, walled each side, ending at a buried wall.
            Direction down = facing(turn(k, 0, 1)[0], turn(k, 0, 1)[1]);
            BlockState stair = c.block("$sandstone_stairs").setValue(BlockStateProperties.HORIZONTAL_FACING, down.getOpposite());
            for (int s = 0; s < 5; s++) {
                int v = 4 + s, sy = base - s;
                for (int u = -2; u <= 2; u++) {
                    int[] o = turn(k, u, v);
                    int x = ax + o[0], z = az + o[1];
                    if (Math.abs(u) == 2) {
                        for (int y = sy - 1; y <= base; y++) c.set(x, y, z, ss);
                        continue;
                    }
                    for (int y = sy + 1; y <= base + 4; y++) c.set(x, y, z, air);
                    c.set(x, sy, z, s == 4 ? ss : stair);
                    c.set(x, sy - 1, z, ss);
                }
            }
            for (int u = -2; u <= 2; u++) {
                int[] o = turn(k, u, 9);
                for (int y = base - 5; y <= base; y++) c.set(ax + o[0], y, az + o[1], y == base - 2 ? chis : ss);
            }
        }
    }

    /** Shade awnings of wool on fence posts, in the local colours. */
    static final class Awnings implements Pieces.Piece {
        final double[] count, size, distance;
        final int height;
        final List<String> cloth;

        Awnings(JsonObject o) {
            count = range(o, "count", 2, 2);
            size = range(o, "size", 3, 4);
            distance = range(o, "distance", 4, 7);
            height = (int) num(o, "height", 3);
            cloth = strs(o, "cloth", List.of("minecraft:brown_wool", "minecraft:orange_wool", "minecraft:red_wool"));
        }

        public void place(DressCtx c, int index) {
            SplittableRandom r = c.rng(index);
            int n = roll(r, count);
            double start = r.nextDouble() * Math.PI * 2;
            for (int i = 0; i < n; i++) {
                double a = start + i * Math.PI * 2 / n + (r.nextDouble() - 0.5) * 0.6, d = rollD(r, distance);
                int w = roll(r, size), dd = roll(r, size);
                BlockState cl = c.block(cloth.get(r.nextInt(cloth.size())));
                int x0 = (int) Math.floor(c.region.x() + Math.cos(a) * d), z0 = (int) Math.floor(c.region.z() + Math.sin(a) * d);
                if (!c.inChunk(x0, z0) || !c.dry(x0, z0)) continue;
                int top = c.ground(x0, z0) + height + 1;
                BlockState fence = c.block("$fence");
                for (int[] corner : new int[][] {{0, 0}, {w - 1, 0}, {0, dd - 1}, {w - 1, dd - 1}}) {
                    int x = x0 + corner[0], z = z0 + corner[1];
                    for (int y = c.ground(x, z) + 1; y < top; y++) c.place(x, y, z, fence);
                }
                for (int u = 0; u < w; u++) for (int v = 0; v < dd; v++) c.place(x0 + u, top, z0 + v, cl);
            }
        }
    }

    // ---------- Emerald Tropics

    /**
     * A mossy rock face in a crescent round the back of a deep green pool, a thin waterfall dropping from a
     * notch in its top into the pool; vines down its face. The back is the uphill side. Sometimes a little
     * cave behind the fall.
     */
    static final class Grotto implements Pieces.Piece {
        final double[] height;
        final double radius, cave;

        Grotto(JsonObject o) {
            height = range(o, "height", 7, 10);
            radius = num(o, "radius", 3.5);
            cave = num(o, "cave_chance", 0.3);
        }

        public void place(DressCtx c, int index) {
            int ax = (int) Math.floor(c.region.x()), az = (int) Math.floor(c.region.z());
            if (!c.inChunk(ax, az) || !c.dry(ax, az)) return;
            SplittableRandom r = c.rng(index);
            int wallH = roll(r, height);
            boolean hollow = r.nextDouble() < cave;
            // The back is uphill.
            int bx = 0, bz = 1, best = Integer.MIN_VALUE;
            for (Direction d : SIDES) {
                int h = c.planned(ax + d.getStepX() * 10, az + d.getStepZ() * 10);
                if (h > best) {
                    best = h;
                    bx = d.getStepX();
                    bz = d.getStepZ();
                }
            }
            int px = ax + bx, pz = az + bz; // the pool's middle, a step toward the back
            long seed = c.region.seed() ^ 0x6077L;
            int R = (int) Math.ceil(radius) + 4;
            // Pool cells, and its level: the lowest ground among them.
            int level = Integer.MAX_VALUE;
            for (int a = -R; a <= R; a++) for (int b = -R; b <= R; b++) if (pool(seed, a, b)) level = Math.min(level, c.ground(px + a, pz + b));
            BlockState stone = Blocks.STONE.defaultBlockState(), mossy = Blocks.MOSSY_COBBLESTONE.defaultBlockState(), water = Blocks.WATER.defaultBlockState(),
                    air = Blocks.AIR.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState(), grass = Blocks.GRASS_BLOCK.defaultBlockState();
            int top = level + wallH;
            // The wall.
            for (int a = -R; a <= R; a++) for (int b = -R; b <= R; b++) {
                if (!wall(seed, a, b, bx, bz)) continue;
                int x = px + a, z = pz + b;
                double along = (a * bx + b * bz) / Math.max(1e-6, Math.hypot(a, b));
                int h = top - (int) Math.round((1 - along) * 4) + (int) Math.round((noise(seed, x, z, 2.5) - 0.5) * 3);
                int g = c.ground(x, z);
                for (int y = Math.min(g, level) + 1; y <= h; y++) c.set(x, y, z, hash01(c, 0x57L, x, y * 31 + z) < 0.35 ? mossy : stone);
                c.support(x, Math.min(g, level) + 1, z, stone, 6);
                if (hash01(c, 0x60L, x, z) < 0.5) c.set(x, h + 1, z, Blocks.MOSS_CARPET.defaultBlockState());
            }
            // The pool.
            for (int a = -R; a <= R; a++) for (int b = -R; b <= R; b++) {
                if (!pool(seed, a, b)) continue;
                int x = px + a, z = pz + b;
                double d = Math.hypot(a, b);
                int depth = Math.max(1, (int) Math.round(3 * (1 - d / (radius + 1))));
                int g = c.ground(x, z);
                for (int y = level + 1; y <= Math.max(g, level) + 2; y++) c.set(x, y, z, air);
                for (int y = level - depth + 1; y <= level; y++) c.set(x, y, z, water);
                c.set(x, level - depth, z, hash01(c, 0x61L, x, z) < 0.5 ? Blocks.GRAVEL.defaultBlockState() : Blocks.CLAY.defaultBlockState());
                for (Direction s : SIDES) {
                    int na = a + s.getStepX(), nb = b + s.getStepZ();
                    if (pool(seed, na, nb) || wall(seed, na, nb, bx, bz)) continue;
                    int nx = px + na, nz = pz + nb, ng = c.ground(nx, nz);
                    for (int y = ng + 1; y <= level; y++) c.set(nx, y, nz, y == level ? grass : dirt);
                }
            }
            // The fall: a source in a notch at the top of the first wall block behind the pool, falling into it.
            int k = 0;
            while (k < R && pool(seed, k * bx, k * bz)) k++;
            int fx = px + (k - 1) * bx, fz = pz + (k - 1) * bz, nx = px + k * bx, nz = pz + k * bz;
            int ny = top;
            int ex = bz, ez = bx; // across the fall
            for (int s = -1; s <= 1; s++) {
                for (int y = level + 1; y <= ny + 1; y++) {
                    if (s != 0) c.set(nx + ex * s, y, nz + ez * s, stone);
                    c.set(nx + bx + ex * s, y, nz + bz + ez * s, stone);
                }
            }
            for (int y = level + 1; y <= ny; y++) c.set(nx, y, nz, y == ny ? water : stone);
            c.set(nx, ny + 1, nz, air);
            BlockState falling = water.setValue(LiquidBlock.LEVEL, 8);
            for (int y = level + 1; y <= ny; y++) c.set(fx, y, fz, falling);
            c.level.scheduleTick(new BlockPos(nx, ny, nz), Fluids.WATER, 1);
            if (hollow) for (int y = level + 1; y <= level + 2; y++) {
                c.set(nx, y, nz, air);
                c.set(nx + bx, y, nz + bz, air);
            }
            // Vines down the wall's open faces.
            for (int a = -R; a <= R; a++) for (int b = -R; b <= R; b++) {
                if (!wall(seed, a, b, bx, bz)) continue;
                for (Direction s : SIDES) {
                    int na = a + s.getStepX(), nb = b + s.getStepZ();
                    if (wall(seed, na, nb, bx, bz) || hash01(c, 0x62L + s.ordinal(), px + a, pz + b) > 0.3) continue;
                    int x = px + na, z = pz + nb;
                    int y = top - 1;
                    while (y > level && !c.get(px + a, y, pz + b).isSolid()) y--;
                    int len = 2 + (int) (hash01(c, 0x63L, x, z) * 5);
                    for (int t = 0; t < len && y - t > level; t++) {
                        if (!c.get(x, y - t, z).isAir()) break;
                        c.set(x, y - t, z, Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(s.getOpposite()), true));
                    }
                }
            }
        }

        boolean pool(long seed, int a, int b) {
            return Math.hypot(a, b) <= radius * (1 + 0.2 * (noise(seed ^ 0x9L, a, b, 2) - 0.5));
        }

        boolean wall(long seed, int a, int b, int bx, int bz) {
            if (pool(seed, a, b)) return false;
            double d = Math.hypot(a, b);
            if (d > radius + 3.2 || d < 0.5) return false;
            return (a * bx + b * bz) / d > Math.cos(Math.toRadians(75));
        }
    }

    /**
     * A bamboo thicket that is never a circle (the user: "make sure its not always a perfect circle Very
     * irregular!!"): a ragged outline with lobes and bays from noise, clearings inside, stray clumps outside,
     * on dark podzol.
     */
    static final class Bamboo implements Pieces.Piece {
        final double[] height;
        final double density;

        Bamboo(JsonObject o) {
            height = range(o, "height", 6, 14);
            density = num(o, "density", 0.85);
        }

        public void place(DressCtx c, int index) {
            SplittableRandom r = c.rng(index);
            double p1 = r.nextDouble() * 6.283, p2 = r.nextDouble() * 6.283;
            long seed = c.region.seed() ^ (0xBA3B00L + index);
            BlockState podzol = Blocks.PODZOL.defaultBlockState();
            for (int dz = 0; dz < 16; dz++) for (int dx = 0; dx < 16; dx++) {
                int x = c.x0 + dx, z = c.z0 + dz;
                double in = c.region.inside(x + 0.5, z + 0.5);
                if (in > 1.3) continue;
                boolean thicket = thicket(seed, p1, p2, c, x, z, in);
                boolean stray = !thicket && in < 1.2 && noise(seed ^ 0x57A7L, x, z, 2.2) > 0.78;
                if (!thicket && !stray) continue;
                if (!c.dry(x, z)) continue;
                int g = c.ground(x, z);
                BlockState here = c.get(x, g, z);
                if (thicket && (here.is(Blocks.GRASS_BLOCK) || here.is(Blocks.DIRT) || here.is(Blocks.COARSE_DIRT))) c.set(x, g, z, podzol);
                double u = hash01(c, 0xBA3L + index, x, z);
                if (u > (stray ? 0.6 : density)) continue;
                int h = (int) Math.round(height[0] + (height[1] - height[0]) * hash01(c, 0xBA4L + index, x, z));
                boolean clear = true;
                for (int k = 1; k <= h && clear; k++) clear = c.get(x, g + k, z).isAir() || c.get(x, g + k, z).canBeReplaced();
                if (!clear || !Blocks.BAMBOO.defaultBlockState().canSurvive(c.level, new BlockPos(x, g + 1, z))) continue;
                int age = h >= 10 ? 1 : 0;
                for (int k = 1; k <= h; k++) {
                    BambooLeaves leaves = k >= h - 1 ? BambooLeaves.LARGE : k == h - 2 ? BambooLeaves.SMALL : BambooLeaves.NONE;
                    c.set(x, g + k, z, Blocks.BAMBOO.defaultBlockState().setValue(BlockStateProperties.AGE_1, age)
                            .setValue(BlockStateProperties.BAMBOO_LEAVES, leaves).setValue(BlockStateProperties.STAGE, k == h ? 1 : 0));
                }
            }
        }

        static boolean thicket(long seed, double p1, double p2, DressCtx c, int x, int z, double in) {
            double th = Math.atan2(z + 0.5 - c.region.z(), x + 0.5 - c.region.x());
            double edge = 0.66 + 0.17 * Math.sin(3 * th + p1) + 0.1 * Math.sin(5 * th + p2) + 0.4 * (noise(seed, x, z, 6) - 0.5);
            return in < edge && noise(seed ^ 0xC1EAL, x, z, 3.2) > 0.2;
        }
    }

    /** A small three-tier stone shrine swallowed by the jungle: a stair up one side, an altar on top, moss and vines. */
    static final class Shrine implements Pieces.Piece {
        final List<String> blocks;

        Shrine(JsonObject o) {
            blocks = strs(o, "blocks", List.of("minecraft:cobblestone", "minecraft:mossy_cobblestone", "minecraft:mossy_stone_bricks", "minecraft:stone_bricks"));
        }

        public void place(DressCtx c, int index) {
            int ax = (int) Math.floor(c.region.x()), az = (int) Math.floor(c.region.z());
            if (!c.inChunk(ax, az) || !c.dry(ax, az)) return;
            SplittableRandom r = c.rng(index);
            int k = r.nextInt(4);
            int y0 = c.ground(ax, az);
            int[] radii = {5, 3, 1};
            for (int lv = 0; lv < 3; lv++) {
                int rr = radii[lv];
                for (int a = -rr; a <= rr; a++) for (int b = -rr; b <= rr; b++) {
                    int x = ax + a, z = az + b;
                    for (int h = 1; h <= 2; h++) c.set(x, y0 + lv * 2 + h, z, c.block(blocks.get((int) (hash01(c, 0x5A1L + lv, x, z * 7 + h) * blocks.size()))));
                    if (lv == 0) c.support(x, y0 + 1, z, c.block(blocks.get(0)), 8);
                }
            }
            // The stair up one side.
            int[] out = turn(k, 0, 1);
            Direction up = facing(-out[0], -out[1]);
            BlockState stair = c.block("minecraft:stone_brick_stairs").setValue(BlockStateProperties.HORIZONTAL_FACING, up);
            for (int s = 0; s < 6; s++) {
                for (int u = -1; u <= 1; u++) {
                    int[] o = turn(k, u, 6 - s);
                    int x = ax + o[0], z = az + o[1], y = y0 + 1 + s;
                    c.set(x, y, z, stair);
                    c.set(x, y + 1, z, Blocks.AIR.defaultBlockState());
                    c.support(x, y, z, c.block(blocks.get(0)), 8);
                }
            }
            // The altar.
            c.set(ax, y0 + 7, az, Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
            c.set(ax, y0 + 8, az, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 1 + r.nextInt(3)).setValue(BlockStateProperties.LIT, false));
            // Moss on the tiers' tops and vines down their sides.
            for (int a = -6; a <= 6; a++) for (int b = -6; b <= 6; b++) {
                int x = ax + a, z = az + b;
                int y = y0 + 8;
                while (y > y0 && c.get(x, y, z).isAir()) y--;
                if (y > y0 && c.get(x, y, z).isSolid() && hash01(c, 0x5A5L, x, z) < 0.35) c.place(x, y + 1, z, Blocks.MOSS_CARPET.defaultBlockState());
            }
            for (int a = -6; a <= 6; a++) for (int b = -6; b <= 6; b++) {
                if (Math.max(Math.abs(a), Math.abs(b)) != 6 || Math.min(Math.abs(a), Math.abs(b)) > 5 || hash01(c, 0x5A6L, ax + a, az + b) > 0.4) continue;
                int x = ax + a, z = az + b;
                Direction toward = facing(-Integer.signum(Math.abs(a) == 6 ? a : 0), -Integer.signum(Math.abs(b) == 6 && Math.abs(a) != 6 ? b : 0));
                for (int h = 2; h >= 1; h--) {
                    if (!c.get(x, y0 + h, z).isAir()) break;
                    c.set(x, y0 + h, z, Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(toward), true));
                }
            }
        }
    }
}
