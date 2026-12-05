package com.seaweed.grandatlas.world.region.dress;

import com.seaweed.grandatlas.core.region.Region;
import java.util.HashMap;
import java.util.Map;
import java.util.SplittableRandom;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * What a dressing piece works with while one chunk is decorated: the region, its palette, the chunk, and
 * safe ways to read the ground and set blocks. An object piece (anchored) is built whole by the chunk that
 * holds its anchor and may reach 16 blocks past that chunk (never further: the game allows writes only in
 * the chunks round the one being decorated); a spread piece works column by column inside the chunk.
 * Everything a piece decides comes from the region's seed, never from the chunk, so the result is the
 * same whichever chunk is decorated first.
 */
public final class DressCtx {
    public final WorldGenLevel level;
    public final ChunkGenerator generator;
    public final Region region;
    public final Palette palette;
    /** The terrain core: the planned ground, the same from every chunk (unlike the blocks, which may not be there yet). */
    public final com.seaweed.grandatlas.core.AtlasCore core;
    /** The chunk being decorated: its first block's x and z. */
    public final int x0, z0;
    private final Map<String, BlockState> parsed = new HashMap<>();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    DressCtx(WorldGenLevel level, ChunkGenerator generator, Region region, Palette palette, int x0, int z0, com.seaweed.grandatlas.core.AtlasCore core) {
        this.core = core;
        this.level = level;
        this.generator = generator;
        this.region = region;
        this.palette = palette;
        this.x0 = x0;
        this.z0 = z0;
    }

    /** A random stream for one piece and purpose, from the region's seed only. */
    public SplittableRandom rng(long salt) {
        return new SplittableRandom(com.seaweed.grandatlas.core.noise.GradientNoise.mix(region.seed() ^ salt * 0x9E3779B97F4A7C15L));
    }

    public boolean inChunk(int x, int z) {
        return x >= x0 && x < x0 + 16 && z >= z0 && z < z0 + 16;
    }

    /** True if a block may be set there from this chunk (it or one of its eight neighbours). */
    boolean writable(int x, int z) {
        return Math.abs(Math.floorDiv(x, 16) - (x0 >> 4)) <= 1 && Math.abs(Math.floorDiv(z, 16) - (z0 >> 4)) <= 1;
    }

    /** The top solid block of the ground (before trees: at this step they aren't there yet). */
    public int ground(int x, int z) {
        return level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
    }

    /** True where the ground's top is dry land, not under water or ice-covered water. */
    public boolean dry(int x, int z) {
        int y = ground(x, z);
        return level.getFluidState(pos.set(x, y + 1, z)).isEmpty() && level.getFluidState(pos.set(x, y, z)).isEmpty();
    }

    /** The top of the planned ground at a column (the core's, before rivers' banks are dressed): any chunk may ask. */
    public int planned(int x, int z) {
        return core.column(x, z).surfaceY();
    }

    public BlockState get(int x, int y, int z) {
        return level.getBlockState(pos.set(x, y, z));
    }

    public void set(int x, int y, int z, BlockState s) {
        if (!writable(x, z) || level.isOutsideBuildHeight(y)) return;
        level.setBlock(pos.set(x, y, z), s, 2);
    }

    /** Sets a block only into air or something replaceable (grass, flowers, snow layers). */
    public void place(int x, int y, int z, BlockState s) {
        if (!writable(x, z)) return;
        BlockState here = get(x, y, z);
        if (here.isAir() || here.canBeReplaced() && here.getFluidState().isEmpty()) set(x, y, z, s);
    }

    /** Fills air and plants under a block placed above the ground, so nothing floats (up to {@code depth} blocks). */
    public void support(int x, int y, int z, BlockState s, int depth) {
        for (int k = 1; k <= depth; k++) {
            BlockState b = get(x, y - k, z);
            if (!(b.isAir() || b.canBeReplaced())) return;
            set(x, y - k, z, s);
        }
    }

    /** A block from text: an id with optional properties, or a palette word ("$log", "$canvas"). */
    public BlockState block(String text) {
        String t = palette.resolve(text);
        return parsed.computeIfAbsent(t, k -> {
            try {
                return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), k, false).blockState();
            } catch (Exception e) {
                com.seaweed.grandatlas.GrandAtlas.LOG.warn("Grand Atlas region dressing: bad block '{}' ({})", k, e.getMessage());
                return Blocks.AIR.defaultBlockState();
            }
        });
    }

    /** A point inside the footprint: angle and distance as shares of the ellipse (0 centre, 1 edge). */
    public int[] point(double angle, double share) {
        double c = Math.cos(region.angle()), s = Math.sin(region.angle());
        double lu = Math.cos(angle) * region.a() * share, lv = Math.sin(angle) * region.b() * share;
        return new int[] {(int) Math.floor(region.x() + lu * c - lv * s), (int) Math.floor(region.z() + lu * s + lv * c)};
    }

    /**
     * The spot a centred piece stands on: the centre, or with {@code offset} above 0 a point that far out
     * (as a share of the footprint), in one direction per region, so every piece given an offset meets there.
     */
    public int[] anchor(double offset) {
        if (offset <= 0) return new int[] {(int) Math.floor(region.x()), (int) Math.floor(region.z())};
        return point(rng(0xF1AEL).nextDouble() * Math.PI * 2, offset);
    }

    /** A random point inside the footprint, out to {@code within} of its size. */
    public int[] scatter(SplittableRandom r, double within) {
        return point(r.nextDouble() * Math.PI * 2, within * Math.sqrt(r.nextDouble()));
    }
}
