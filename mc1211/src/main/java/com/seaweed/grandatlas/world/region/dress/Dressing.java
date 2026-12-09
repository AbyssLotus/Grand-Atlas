package com.seaweed.grandatlas.world.region.dress;

import com.mojang.serialization.MapCodec;
import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.core.region.Region;
import com.seaweed.grandatlas.core.region.RegionMap;
import com.seaweed.grandatlas.world.AtlasFeature;
import com.seaweed.grandatlas.world.region.RegionType;
import com.seaweed.grandatlas.world.region.Regions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;

/**
 * {@code grandatlas:region_dressing} (docs/REGIONS.md, D2): for each chunk, the regions touching it place
 * their dressing pieces. Runs at surface_structures, before trees and plants; trees keep out of each
 * region's clearing ({@link #keepsClear}).
 */
public record Dressing() implements AtlasFeature {
    public static final MapCodec<Dressing> CODEC = MapCodec.unit(Dressing::new);

    /** Set while a piece places a configured feature of its own (its trees ignore the clearing). */
    static final ThreadLocal<Boolean> PLACING = new ThreadLocal<>();

    /** Each region type's pieces, read once per loaded type (keyed by the type object itself). */
    private static final Map<RegionType, List<Pieces.Piece>> PIECES = new ConcurrentHashMap<>();

    @Override
    public MapCodec<Dressing> codec() {
        return CODEC;
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        ServerLevel server = level.getLevel();
        Regions.Built b = Regions.of(server);
        if (b == null) return false;
        int x0 = origin.getX() & ~15, z0 = origin.getZ() & ~15;
        RegionMap map = b.world().mapAt(x0 + 8, z0 + 8);
        boolean placed = false;
        for (Region r : map.regions()) {
            double reach = r.reach() + 16;
            if (r.x() + reach < x0 || r.x() - reach > x0 + 16 || r.z() + reach < z0 || r.z() - reach > z0 + 16) continue;
            RegionType type = b.types().get(r.def().id());
            if (type == null || type.dressing().isEmpty()) continue;
            // none in or against a Yappling village
            if (com.seaweed.grandatlas.world.village.YapplingVillages.keepsClear(level, (int) r.x(), (int) r.z(), (int) r.reach() + 8)) continue;
            List<Pieces.Piece> pieces = PIECES.computeIfAbsent(type, t -> {
                List<Pieces.Piece> l = new ArrayList<>();
                for (var e : t.dressing()) {
                    Pieces.Piece p = Pieces.parse(r.def().id(), e);
                    if (p != null) l.add(p);
                }
                return List.copyOf(l);
            });
            DressCtx c = new DressCtx(level, generator, r, palette(server, b, r), x0, z0, b.core());
            for (int i = 0; i < pieces.size(); i++) {
                try {
                    pieces.get(i).place(c, i);
                } catch (RuntimeException e) {
                    GrandAtlas.LOG.warn("Grand Atlas region dressing: {} piece {} failed at {} {}: {}", r.def().id(), i, x0, z0, e.toString());
                }
            }
            placed = true;
        }
        return placed;
    }

    /** The region's palette, from the biome at its centre (the same from every chunk). */
    private static Palette palette(ServerLevel level, Regions.Built b, Region r) {
        int x = (int) Math.floor(r.x()), z = (int) Math.floor(r.z());
        int y = b.core().column(x, z).surfaceY();
        net.minecraft.core.Holder<Biome> biome = level.getChunkSource().getGenerator().getBiomeSource()
                .getNoiseBiome(x >> 2, y >> 2, z >> 2, level.getChunkSource().randomState().sampler());
        return Palette.of(biome);
    }

    /**
     * True where trees and huge mushrooms should not grow: inside a region's clearing (its type's
     * {@code clear} share of the footprint). A piece's own trees are let through.
     */
    /**
     * True when a tree rooted at {@code pos} whose crown spreads {@code crown} blocks would reach into a
     * clearing: the trunk and eight points round the crown's edge are tested.
     */
    public static boolean keepsClear(WorldGenLevel level, BlockPos pos, int crown) {
        if (keepsClear(level, pos)) return true;
        // a tree's crown reaching over a Yappling village's walls
        if (crown > 0 && PLACING.get() == null && com.seaweed.grandatlas.world.village.YapplingVillages.keepsClear(level, pos.getX(), pos.getZ(), crown)) return true;
        if (crown <= 0 || PLACING.get() != null || Regions.of(level.getLevel()) == null) return false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if ((dx | dz) == 0) continue;
                int d = dx != 0 && dz != 0 ? crown * 7 / 10 : crown;
                if (keepsClear(level, p.set(pos.getX() + dx * d, 0, pos.getZ() + dz * d))) return true;
            }
        }
        return false;
    }

    public static boolean keepsClear(WorldGenLevel level, BlockPos pos) {
        if (PLACING.get() != null) return false;
        // Inside a Yappling village's walls (and a block past them): its streets stay clear.
        if (com.seaweed.grandatlas.world.village.YapplingVillages.keepsClear(level, pos.getX(), pos.getZ(), 1)) return true;
        Regions.Built b = Regions.of(level.getLevel());
        if (b == null) return false;
        double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
        for (Region r : b.world().mapAt(x, z).regions()) {
            RegionType t = b.types().get(r.def().id());
            if (t == null || t.clear() <= 0) continue;
            double reach = r.reach() * t.clear();
            if (Math.abs(r.x() - x) > reach || Math.abs(r.z() - z) > reach) continue;
            if (r.inside(x, z) <= t.clear()) return true;
        }
        return false;
    }
}
