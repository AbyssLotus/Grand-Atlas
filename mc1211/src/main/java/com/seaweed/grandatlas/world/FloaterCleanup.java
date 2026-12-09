package com.seaweed.grandatlas.world;

import com.mojang.serialization.MapCodec;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.ColumnSample;
import java.util.ArrayDeque;
import java.util.BitSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import javax.annotation.Nullable;

/**
 * {@code grandatlas:floater_cleanup}: wherever the ground is shaped in 3D (the roughness noise,
 * wind-carved rock, clefts and undercuts) a bit of the surface can be cut loose, leaving rock
 * floating in the air. This removes it: within the chunk, everything solid that isn't joined to
 * the ground below is cleared; a piece touching the chunk's side is judged a chunk further out.
 *
 * <p>Runs at local_modifications, before trees: leaves and logs aren't there yet to confuse it.
 */
public record FloaterCleanup() implements AtlasFeature {
    public static final MapCodec<FloaterCleanup> CODEC = MapCodec.unit(FloaterCleanup::new);
    private static final int[][] STEPS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    @Override
    public MapCodec<FloaterCleanup> codec() {
        return CODEC;
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator chunkGenerator, RandomSource random, BlockPos origin) {
        AtlasCore core = core(level.getLevel());
        if (core == null) return false;
        int x0 = origin.getX() & ~15, z0 = origin.getZ() & ~15;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        boolean carved = false;
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                ColumnSample c = core.column(x0 + dx, z0 + dz);
                // Wherever anything 3D shapes the ground: the roughness noise (from 0.3, where it's
                // strong enough to cut a ledge loose), wind-carved rock, a cleft or undercut. Only crag
                // country (roughness over 1) was cleaned, and loose rock hung on Megarange slopes and in
                // the Rock Desert (docs/TERRAIN_SWEEP_2026-12-08.md, A5).
                carved |= c.roughness() > 0.3 || c.rock() > 0 || c.sculpt() != null;
                // (down to a wind-carved rock's foot: caves in a 120-block tower cut pieces loose below 72)
                lo = Math.min(lo, c.surfaceY() - (int) Math.max(0, c.rock() - 48));
                hi = Math.max(hi, c.surfaceY());
            }
        }
        if (!carved) return false;
        if (!core.skyIsles().near(x0 + 8, z0 + 8).isEmpty()) return false; // an isle floats on purpose
        lo -= 72;
        hi += 40; // wind-carved rock and crag shelves stand over the surface the core reports
        int h = hi - lo + 1;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        // First the chunk alone, held up from below only.
        BitSet solid = read(level, pos, x0, z0, 16, lo, h);
        BitSet joined = flood(solid, 16, h, false);
        BitSet loose = (BitSet) solid.clone();
        loose.andNot(joined);
        if (loose.isEmpty()) return false;
        // Something loose touches the chunk's side: it may be held from next door. Look a chunk further
        // each way (the region can read its neighbours), held up from below or from that wider ring's
        // edge, and clear only what is loose in this chunk.
        boolean side = false;
        for (int k = loose.nextSetBit(0); k >= 0 && !side; k = loose.nextSetBit(k + 1)) {
            int dx = k & 15, dz = (k >> 4) & 15;
            side = dx == 0 || dz == 0 || dx == 15 || dz == 15;
        }
        boolean cleared = false;
        if (!side) {
            for (int k = loose.nextSetBit(0); k >= 0; k = loose.nextSetBit(k + 1)) {
                level.setBlock(pos.set(x0 + (k & 15), lo + (k >> 8), z0 + ((k >> 4) & 15)), Blocks.AIR.defaultBlockState(), 2);
                cleared = true;
            }
            return cleared;
        }
        BitSet wide = readWide(level, pos, x0 - 16, z0 - 16, lo, h);
        // The ring's edge holds only ground under the surface there: holding anything that touched the edge,
        // a piece across two chunks was kept by one (it ran past that chunk's ring) and cleared by the other,
        // and its kept half floated (the sweep's re-run, 2026-12-08).
        int[] edgeTop = new int[4 * WIDE];
        for (int t = 0; t < WIDE; t++) {
            edgeTop[t] = core.column(x0 - 16 + t, z0 - 16).surfaceY() - 8 - lo;
            edgeTop[WIDE + t] = core.column(x0 - 16 + t, z0 + 31).surfaceY() - 8 - lo;
            edgeTop[2 * WIDE + t] = core.column(x0 - 16, z0 - 16 + t).surfaceY() - 8 - lo;
            edgeTop[3 * WIDE + t] = core.column(x0 + 31, z0 - 16 + t).surfaceY() - 8 - lo;
        }
        BitSet held = floodWide(wide, h, edgeTop);
        for (int k = loose.nextSetBit(0); k >= 0; k = loose.nextSetBit(k + 1)) {
            int dx = k & 15, dz = (k >> 4) & 15, y = k >> 8;
            if (held.get(wideIndex(dx + 16, y, dz + 16))) continue;
            level.setBlock(pos.set(x0 + dx, lo + y, z0 + dz), Blocks.AIR.defaultBlockState(), 2);
            cleared = true;
        }
        return cleared;
    }

    private static BitSet read(WorldGenLevel level, BlockPos.MutableBlockPos pos, int x0, int z0, int w, int lo, int h) {
        BitSet solid = new BitSet(16 * 16 * h);
        for (int y = 0; y < h; y++) {
            for (int dz = 0; dz < 16; dz++) {
                for (int dx = 0; dx < 16; dx++) {
                    if (solid(level.getBlockState(pos.set(x0 + dx, lo + y, z0 + dz)))) solid.set(index(dx, y, dz));
                }
            }
        }
        return solid;
    }

    /** Everything solid joined to the bottom layer (and, if {@code sides}, to the chunk's sides). */
    private static BitSet flood(BitSet solid, int w, int h, boolean sides) {
        BitSet joined = new BitSet(16 * 16 * h);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int y = 0; y < h; y++) {
            for (int dz = 0; dz < 16; dz++) {
                for (int dx = 0; dx < 16; dx++) {
                    if (y != 0 && (!sides || dx != 0 && dz != 0 && dx != 15 && dz != 15)) continue;
                    int k = index(dx, y, dz);
                    if (solid.get(k) && !joined.get(k)) {
                        joined.set(k);
                        queue.add(k);
                    }
                }
            }
        }
        while (!queue.isEmpty()) {
            int k = queue.poll();
            int dx = k & 15, dz = (k >> 4) & 15, y = k >> 8;
            for (int[] o : STEPS) {
                int nx = dx + o[0], ny = y + o[1], nz = dz + o[2];
                if (nx < 0 || nz < 0 || ny < 0 || nx > 15 || nz > 15 || ny >= h) continue;
                int n = index(nx, ny, nz);
                if (solid.get(n) && !joined.get(n)) {
                    joined.set(n);
                    queue.add(n);
                }
            }
        }
        return joined;
    }

    private static final int WIDE = 48;

    private static BitSet readWide(WorldGenLevel level, BlockPos.MutableBlockPos pos, int x0, int z0, int lo, int h) {
        BitSet solid = new BitSet(WIDE * WIDE * h);
        for (int y = 0; y < h; y++) {
            for (int dz = 0; dz < WIDE; dz++) {
                for (int dx = 0; dx < WIDE; dx++) {
                    if (solid(level.getBlockState(pos.set(x0 + dx, lo + y, z0 + dz)))) solid.set(wideIndex(dx, y, dz));
                }
            }
        }
        return solid;
    }

    private static BitSet floodWide(BitSet solid, int h, int[] edgeTop) {
        BitSet joined = new BitSet(WIDE * WIDE * h);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int y = 0; y < h; y++) {
            for (int dz = 0; dz < WIDE; dz++) {
                for (int dx = 0; dx < WIDE; dx++) {
                    if (y != 0) {
                        // the outer sides, under the ground's surface there
                        int top = dz == 0 ? edgeTop[dx] : dz == WIDE - 1 ? edgeTop[WIDE + dx] : dx == 0 ? edgeTop[2 * WIDE + dz] : dx == WIDE - 1 ? edgeTop[3 * WIDE + dz] : -1;
                        if (y > top) continue;
                    }
                    int k = wideIndex(dx, y, dz);
                    if (solid.get(k) && !joined.get(k)) {
                        joined.set(k);
                        queue.add(k);
                    }
                }
            }
        }
        while (!queue.isEmpty()) {
            int k = queue.poll();
            int dx = k % WIDE, dz = (k / WIDE) % WIDE, y = k / (WIDE * WIDE);
            for (int[] o : STEPS) {
                int nx = dx + o[0], ny = y + o[1], nz = dz + o[2];
                if (nx < 0 || nz < 0 || ny < 0 || nx >= WIDE || nz >= WIDE || ny >= h) continue;
                int n = wideIndex(nx, ny, nz);
                if (solid.get(n) && !joined.get(n)) {
                    joined.set(n);
                    queue.add(n);
                }
            }
        }
        return joined;
    }

    /** Ground that must be held up: not air or fluid, and not ice (an iceberg floats, and is left alone). */
    private static boolean solid(BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && !s.is(BlockTags.ICE) && !s.is(Blocks.SNOW_BLOCK);
    }

    private static int wideIndex(int dx, int y, int dz) {
        return (y * WIDE + dz) * WIDE + dx;
    }

    private static int index(int dx, int y, int dz) {
        return (y << 8) | (dz << 4) | dx;
    }

    private static @Nullable AtlasCore core(ServerLevel level) {
        return CoreHandle.coreOf(level);
    }
}
