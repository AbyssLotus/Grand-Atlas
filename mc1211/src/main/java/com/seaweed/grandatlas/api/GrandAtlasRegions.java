package com.seaweed.grandatlas.api;

import com.seaweed.grandatlas.core.region.Region;
import com.seaweed.grandatlas.world.region.Regions;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/**
 * Grand Atlas's public region API (docs/REGIONS_PLAN.md, REG-32 to REG-36): what region a block is in,
 * every region of a level, their sockets, and the nearest region of a type.
 *
 * <p>A level has regions when it is a floor whose config has a {@code regions} block
 * ({@link FloorRegions}); every other level answers with empty lists. The map is worked out once, as the
 * server starts, and is the same for the same world seed and config on every machine. The lookups here
 * are cheap (a few tests against a coarse grid), fine for mob spawns and the HUD. Server side only.
 */
public final class GrandAtlasRegions {
    private GrandAtlasRegions() {}

    /** True if the level has a region map with any regions in it. */
    public static boolean hasRegions(ServerLevel level) {
        return !Regions.of(level).map().isEmpty();
    }

    /**
     * The regions holding a block, innermost first (a dungeon, then its cave, then its canyon). Empty
     * outside every region. {@code y} is not used yet: regions are columns for now (phase R3 adds
     * regions under the ground).
     */
    public static List<RegionInfo> chainAt(ServerLevel level, int x, int y, int z) {
        Regions.Built b = Regions.of(level);
        List<Region> chain = b.map().chainAt(x + 0.5, z + 0.5);
        if (chain.isEmpty()) return List.of();
        List<RegionInfo> out = new ArrayList<>(chain.size());
        for (Region r : chain) out.add(b.infos().get(r.index()));
        return out;
    }

    /** The innermost region at a block, if any. */
    public static Optional<RegionInfo> at(ServerLevel level, BlockPos pos) {
        List<RegionInfo> c = chainAt(level, pos.getX(), pos.getY(), pos.getZ());
        return c.isEmpty() ? Optional.empty() : Optional.of(c.get(0));
    }

    /** Every region of the level, parents before children (index order). */
    public static List<RegionInfo> all(ServerLevel level) {
        return Regions.of(level).infos();
    }

    /** One region by its index, if the level has it. */
    public static Optional<RegionInfo> get(ServerLevel level, int index) {
        List<RegionInfo> all = all(level);
        return index >= 0 && index < all.size() ? Optional.of(all.get(index)) : Optional.empty();
    }

    /** A region's children, in placement order. */
    public static List<RegionInfo> children(ServerLevel level, int index) {
        List<RegionInfo> out = new ArrayList<>();
        for (RegionInfo r : all(level)) if (r.parent() == index) out.add(r);
        return out;
    }

    /** Every socket of the level. */
    public static List<RegionSocket> sockets(ServerLevel level) {
        return Regions.of(level).sockets();
    }

    /** The sockets with a name ({@code dungeon_entrance}), in region order. */
    public static List<RegionSocket> sockets(ServerLevel level, String name) {
        List<RegionSocket> out = new ArrayList<>();
        for (RegionSocket s : sockets(level)) if (s.name().equals(name)) out.add(s);
        return out;
    }

    /** The sockets of one region. */
    public static List<RegionSocket> socketsOf(ServerLevel level, int region) {
        List<RegionSocket> out = new ArrayList<>();
        for (RegionSocket s : sockets(level)) if (s.region() == region) out.add(s);
        return out;
    }

    /** The region of a type nearest a position (by its centre), if the level has one (REG-36). */
    public static Optional<RegionInfo> nearest(ServerLevel level, ResourceLocation type, BlockPos from) {
        RegionInfo best = null;
        double bestD = Double.MAX_VALUE;
        for (RegionInfo r : all(level)) {
            if (!r.type().equals(type)) continue;
            double d = Math.hypot(r.centerX() - from.getX(), r.centerZ() - from.getZ());
            if (d < bestD) {
                bestD = d;
                best = r;
            }
        }
        return Optional.ofNullable(best);
    }
}
