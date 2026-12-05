package com.seaweed.grandatlas.core.region;

import com.seaweed.grandatlas.core.Floor;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A world's regions (docs/REGIONS_PLAN.md): a bounded floor's one map, or, in an endless world, a map
 * per {@link #AREA}-block square built the first time anything asks about it (D1). An area depends only
 * on the world seed, the spec and its own land, so areas come out the same in any order, on any thread,
 * on every machine. Built areas are kept (and dropped all together past {@link #KEEP}; any can be rebuilt
 * exactly). Thread-safe.
 */
public final class RegionWorld {
    /** An endless world's area, blocks a side. */
    public static final int AREA = 1024;
    /** Every region keeps this far inside its area, so neighbours never need each other. */
    public static final int MARGIN = 32;
    /** Areas kept before the cache is emptied (each is a few kilobytes). */
    static final int KEEP = 4096;

    private final Floor floor;
    private final RegionsSpec spec;
    private final long seed;
    private final RegionPlacer.Probe probe;
    private final com.seaweed.grandatlas.core.theme.ThemeField themes;
    private final RegionMap whole; // a bounded floor's map, built up front; null in an endless world
    private final ConcurrentHashMap<Long, CompletableFuture<RegionMap>> areas = new ConcurrentHashMap<>();

    public RegionWorld(Floor floor, RegionsSpec spec, long seed, RegionPlacer.Probe probe) {
        this(floor, spec, seed, probe, null);
    }

    /** With the world's themes (docs/THEMES.md), which weight what fills each area; null for none. */
    public RegionWorld(Floor floor, RegionsSpec spec, long seed, RegionPlacer.Probe probe, com.seaweed.grandatlas.core.theme.ThemeField themes) {
        this.themes = themes;
        this.floor = floor;
        this.spec = spec;
        this.seed = seed;
        this.probe = probe;
        this.whole = floor.bounded() ? RegionPlacer.build(floor, spec, seed, probe, themes) : null;
    }

    public boolean bounded() {
        return whole != null;
    }

    /** The world's themes, or null. */
    public com.seaweed.grandatlas.core.theme.ThemeField themes() {
        return themes;
    }

    public RegionsSpec spec() {
        return spec;
    }

    /** A bounded floor's map (empty in an endless world). */
    public RegionMap whole() {
        return whole != null ? whole : RegionMap.EMPTY;
    }

    /** The map of the area holding (x, z): the floor's whole map, or that area's. */
    public RegionMap mapAt(double x, double z) {
        if (whole != null) return whole;
        return area(Math.floorDiv((int) Math.floor(x), AREA), Math.floorDiv((int) Math.floor(z), AREA));
    }

    /** One area's map (an endless world), built if it hasn't been. */
    public RegionMap area(int i, int j) {
        if (whole != null) return whole;
        long key = ((long) i << 32) ^ (j & 0xFFFFFFFFL);
        CompletableFuture<RegionMap> f = areas.get(key);
        if (f == null) {
            if (areas.size() > KEEP) areas.clear();
            CompletableFuture<RegionMap> mine = new CompletableFuture<>();
            f = areas.putIfAbsent(key, mine);
            if (f == null) {
                f = mine;
                try {
                    mine.complete(RegionPlacer.buildArea(floor, spec, seed, probe, themes, i, j, AREA, MARGIN));
                } catch (RuntimeException e) {
                    areas.remove(key, mine);
                    mine.completeExceptionally(e);
                    throw e;
                }
            }
        }
        return f.join();
    }

    /** True if the area holding (x, z) is built already (or the world is a floor). */
    public boolean isBuilt(double x, double z) {
        if (whole != null) return true;
        long key = ((long) Math.floorDiv((int) Math.floor(x), AREA) << 32) ^ (Math.floorDiv((int) Math.floor(z), AREA) & 0xFFFFFFFFL);
        CompletableFuture<RegionMap> f = areas.get(key);
        return f != null && f.isDone();
    }

    /** The regions holding (x, z), innermost first. */
    public List<Region> chainAt(double x, double z) {
        return mapAt(x, z).chainAt(x, z);
    }

    /** A map and a region in it: what queries over several areas hand back. */
    public record Found(RegionMap map, Region region) {
        public long id() {
            return map.id(region.index());
        }
    }

    /** Every region whose centre lies within {@code radius} of (x, z), nearest first (builds the areas it covers). */
    public List<Found> near(double x, double z, double radius) {
        List<Found> out = new ArrayList<>();
        for (RegionMap m : maps(x, z, radius)) {
            for (Region r : m.regions()) if (Math.hypot(r.x() - x, r.z() - z) <= radius) out.add(new Found(m, r));
        }
        out.sort((p, q) -> Double.compare(Math.hypot(p.region.x() - x, p.region.z() - z), Math.hypot(q.region.x() - x, q.region.z() - z)));
        return out;
    }

    /** The maps covering a square round (x, z) (one, on a floor). */
    public List<RegionMap> maps(double x, double z, double radius) {
        if (whole != null) return List.of(whole);
        List<RegionMap> out = new ArrayList<>();
        int i0 = Math.floorDiv((int) Math.floor(x - radius), AREA), i1 = Math.floorDiv((int) Math.floor(x + radius), AREA);
        int j0 = Math.floorDiv((int) Math.floor(z - radius), AREA), j1 = Math.floorDiv((int) Math.floor(z + radius), AREA);
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) out.add(area(i, j));
        return out;
    }

    /** A region by its world id ({@link RegionMap#id}), or null. */
    public Found byId(long id) {
        int[] a = RegionMap.unpack(id);
        RegionMap m = whole != null ? whole : area(a[0], a[1]);
        return a[2] >= 0 && a[2] < m.regions().size() ? new Found(m, m.get(a[2])) : null;
    }

    /** The nearest region of a type to (x, z), looking out ring by ring to {@code maxRadius} blocks; null if none. */
    public Found nearest(String type, double x, double z, double maxRadius) {
        if (whole != null) {
            List<Region> l = whole.ofType(type, x, z);
            return l.isEmpty() ? null : new Found(whole, l.get(0));
        }
        int ci = Math.floorDiv((int) Math.floor(x), AREA), cj = Math.floorDiv((int) Math.floor(z), AREA);
        int rings = (int) Math.ceil(maxRadius / AREA);
        Found best = null;
        double bestD = Double.MAX_VALUE;
        for (int ring = 0; ring <= rings; ring++) {
            for (int j = cj - ring; j <= cj + ring; j++) {
                for (int i = ci - ring; i <= ci + ring; i++) {
                    if (Math.max(Math.abs(i - ci), Math.abs(j - cj)) != ring) continue;
                    RegionMap m = area(i, j);
                    for (Region r : m.regions()) {
                        if (!r.def().id().equals(type)) continue;
                        double d = Math.hypot(r.x() - x, r.z() - z);
                        if (d < bestD) {
                            bestD = d;
                            best = new Found(m, r);
                        }
                    }
                }
            }
            // Anything in a later ring is at least (ring) areas away.
            if (best != null && bestD <= (double) ring * AREA) break;
        }
        return best != null && bestD <= maxRadius ? best : null;
    }
}
