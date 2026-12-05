package com.seaweed.grandatlas.api;

import com.seaweed.grandatlas.core.region.Region;
import com.seaweed.grandatlas.core.region.RegionMap;
import com.seaweed.grandatlas.core.region.RegionWorld;
import com.seaweed.grandatlas.world.region.Regions;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/**
 * Grand Atlas's public region API (docs/REGIONS.md): what region a block is in, the regions near a
 * place, their sockets, and the nearest region of a type.
 *
 * <p>A level has regions when its dimension file (or, for a floor, its floor config) has a
 * {@code regions} block; Grand Atlas's own overworld has one, unless {@code [regions] enabled} is off.
 * In an endless world each 1024-block area is worked out the first time anything asks (about a tenth of
 * a second), then kept; on a floor the whole map is worked out as the server starts. Either way the
 * answers are the same for the same seed and config on every machine. Lookups in an area already worked
 * out are cheap (a few tests against a coarse grid). Server side only.
 */
public final class GrandAtlasRegions {
    private GrandAtlasRegions() {}

    /** The default reach of {@link #nearest(ServerLevel, ResourceLocation, BlockPos)}, in blocks. */
    public static final int NEAREST_RADIUS = 8192;

    /** True if the level has regions (an endless world's may still be empty in places, such as open sea). */
    public static boolean hasRegions(ServerLevel level) {
        Regions.Built b = Regions.of(level);
        return b != null && (!b.world().bounded() || !b.world().whole().isEmpty());
    }

    /** True if the level is a floor, whose regions are one finite map (see {@link #all}). */
    public static boolean isFinite(ServerLevel level) {
        Regions.Built b = Regions.of(level);
        return b != null && b.world().bounded();
    }

    /**
     * The regions holding a block, innermost first. Empty outside every region. {@code y} is not used
     * yet: regions are columns for now.
     */
    public static List<RegionInfo> chainAt(ServerLevel level, int x, int y, int z) {
        Regions.Built b = Regions.of(level);
        if (b == null) return List.of();
        RegionMap m = b.world().mapAt(x + 0.5, z + 0.5);
        List<Region> chain = m.chainAt(x + 0.5, z + 0.5);
        if (chain.isEmpty()) return List.of();
        List<RegionInfo> out = new ArrayList<>(chain.size());
        for (Region r : chain) out.add(b.info(m, r));
        return out;
    }

    /** The innermost region at a block, if any. */
    public static Optional<RegionInfo> at(ServerLevel level, BlockPos pos) {
        List<RegionInfo> c = chainAt(level, pos.getX(), pos.getY(), pos.getZ());
        return c.isEmpty() ? Optional.empty() : Optional.of(c.get(0));
    }

    /** The regions whose centres lie within {@code radius} blocks of (x, z), nearest first. */
    public static List<RegionInfo> near(ServerLevel level, int x, int z, int radius) {
        Regions.Built b = Regions.of(level);
        if (b == null) return List.of();
        List<RegionInfo> out = new ArrayList<>();
        for (RegionWorld.Found f : b.world().near(x + 0.5, z + 0.5, radius)) out.add(b.info(f.map(), f.region()));
        return out;
    }

    /** Every region of a floor, parents before children. Empty in an endless world: use {@link #near} there. */
    public static List<RegionInfo> all(ServerLevel level) {
        Regions.Built b = Regions.of(level);
        if (b == null || !b.world().bounded()) return List.of();
        RegionMap m = b.world().whole();
        List<RegionInfo> out = new ArrayList<>(m.regions().size());
        for (Region r : m.regions()) out.add(b.info(m, r));
        return out;
    }

    /** One region by its id. */
    public static Optional<RegionInfo> get(ServerLevel level, long id) {
        Regions.Built b = Regions.of(level);
        if (b == null) return Optional.empty();
        RegionWorld.Found f = b.world().byId(id);
        return f == null ? Optional.empty() : Optional.of(b.info(f.map(), f.region()));
    }

    /** A region's children, in placement order. */
    public static List<RegionInfo> children(ServerLevel level, long id) {
        Regions.Built b = Regions.of(level);
        RegionWorld.Found f = b == null ? null : b.world().byId(id);
        if (f == null) return List.of();
        List<RegionInfo> out = new ArrayList<>();
        for (Region r : f.map().children(f.region().index())) out.add(b.info(f.map(), r));
        return out;
    }

    /** The sockets of one region. */
    public static List<RegionSocket> socketsOf(ServerLevel level, long id) {
        Regions.Built b = Regions.of(level);
        RegionWorld.Found f = b == null ? null : b.world().byId(id);
        if (f == null) return List.of();
        List<RegionSocket> out = new ArrayList<>();
        for (RegionMap.Socket s : f.map().sockets()) if (s.region() == f.region().index()) out.add(b.socket(f.map(), s));
        return out;
    }

    /** The sockets within {@code radius} blocks of (x, z), optionally of one name (null for all). */
    public static List<RegionSocket> socketsNear(ServerLevel level, int x, int z, int radius, String name) {
        Regions.Built b = Regions.of(level);
        if (b == null) return List.of();
        List<RegionSocket> out = new ArrayList<>();
        for (RegionMap m : b.world().maps(x + 0.5, z + 0.5, radius)) {
            for (RegionMap.Socket s : m.sockets()) {
                if ((name == null || s.name().equals(name)) && Math.hypot(s.x() - x, s.z() - z) <= radius) out.add(b.socket(m, s));
            }
        }
        return out;
    }

    /** Every socket of a floor, optionally of one name (null for all). Empty in an endless world: use {@link #socketsNear}. */
    public static List<RegionSocket> sockets(ServerLevel level, String name) {
        Regions.Built b = Regions.of(level);
        if (b == null || !b.world().bounded()) return List.of();
        RegionMap m = b.world().whole();
        List<RegionSocket> out = new ArrayList<>();
        for (RegionMap.Socket s : m.sockets()) if (name == null || s.name().equals(name)) out.add(b.socket(m, s));
        return out;
    }

    /** The region of a type nearest a position (by its centre), within {@link #NEAREST_RADIUS} blocks. */
    public static Optional<RegionInfo> nearest(ServerLevel level, ResourceLocation type, BlockPos from) {
        return nearest(level, type, from, NEAREST_RADIUS);
    }

    /** The region of a type nearest a position, within {@code radius} blocks (an endless world works out the areas it searches). */
    public static Optional<RegionInfo> nearest(ServerLevel level, ResourceLocation type, BlockPos from, int radius) {
        Regions.Built b = Regions.of(level);
        if (b == null) return Optional.empty();
        RegionWorld.Found f = b.world().nearest(type.toString(), from.getX() + 0.5, from.getZ() + 0.5, radius);
        return f == null ? Optional.empty() : Optional.of(b.info(f.map(), f.region()));
    }
}
