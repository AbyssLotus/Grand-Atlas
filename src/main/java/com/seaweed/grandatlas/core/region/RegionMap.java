package com.seaweed.grandatlas.core.region;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A dimension's regions (docs/REGIONS_PLAN.md): the tree, their sockets, what the placer had to say,
 * and a coarse grid so "which regions hold this block" is a handful of tests. Built once by
 * {@link RegionPlacer}; read-only after, so any thread may ask.
 */
public final class RegionMap {
    /** An anchor point a region exposes. {@code on} as its type asked; y is the caller's to find. */
    public record Socket(String name, String on, double x, double z, int region) {}

    public static final RegionMap EMPTY = new RegionMap(List.of(), List.of(), List.of(), 0, 0);

    private static final int CELL = 64;

    private final List<Region> regions;
    private final List<Socket> sockets;
    private final List<String> notes;
    private final Map<Long, int[]> grid = new HashMap<>();
    /** The endless world's area this map covers (0, 0 for a floor's whole map). */
    private final int areaI, areaJ;

    RegionMap(List<Region> regions, List<Socket> sockets, List<String> notes, int areaI, int areaJ) {
        this.areaI = areaI;
        this.areaJ = areaJ;
        this.regions = List.copyOf(regions);
        this.sockets = List.copyOf(sockets);
        this.notes = List.copyOf(notes);
        Map<Long, List<Integer>> cells = new HashMap<>();
        for (Region r : this.regions) {
            double reach = r.reach();
            int i0 = Math.floorDiv((int) Math.floor(r.x() - reach), CELL), i1 = Math.floorDiv((int) Math.floor(r.x() + reach), CELL);
            int j0 = Math.floorDiv((int) Math.floor(r.z() - reach), CELL), j1 = Math.floorDiv((int) Math.floor(r.z() + reach), CELL);
            for (int j = j0; j <= j1; j++) {
                for (int i = i0; i <= i1; i++) cells.computeIfAbsent(key(i, j), k -> new ArrayList<>()).add(r.index());
            }
        }
        cells.forEach((k, v) -> grid.put(k, v.stream().mapToInt(Integer::intValue).toArray()));
    }

    private static long key(int i, int j) {
        return ((long) i << 32) ^ (j & 0xFFFFFFFFL);
    }

    public List<Region> regions() {
        return regions;
    }

    public int areaI() {
        return areaI;
    }

    public int areaJ() {
        return areaJ;
    }

    /**
     * A region's id, unique in the whole world: its area and its number in the area's map. On a floor
     * (one map, area 0 0) the id is just the region's index.
     */
    public long id(int index) {
        return id(areaI, areaJ, index);
    }

    public static long id(int i, int j, int index) {
        if (i == 0 && j == 0) return index;
        return ((long) (i & 0xFFFFF) << 44) | ((long) (j & 0xFFFFF) << 24) | (index & 0xFFFFFFL);
    }

    /** The area an id names: {i, j, index}. */
    public static int[] unpack(long id) {
        int i = (int) (id >>> 44) & 0xFFFFF, j = (int) (id >>> 24) & 0xFFFFF, index = (int) (id & 0xFFFFFF);
        if (i >= 0x80000) i -= 0x100000; // sign back from 20 bits
        if (j >= 0x80000) j -= 0x100000;
        return new int[] {i, j, index};
    }

    public List<Socket> sockets() {
        return sockets;
    }

    /** What the placer reported: guarantees placed by closest fit, ones that found no room, and so on. */
    public List<String> notes() {
        return notes;
    }

    public boolean isEmpty() {
        return regions.isEmpty();
    }

    public Region get(int index) {
        return regions.get(index);
    }

    /** The regions holding (x, z), innermost (deepest) first. Empty where there are none. */
    public List<Region> chainAt(double x, double z) {
        int[] here = grid.get(key(Math.floorDiv((int) Math.floor(x), CELL), Math.floorDiv((int) Math.floor(z), CELL)));
        if (here == null) return List.of();
        List<Region> out = new ArrayList<>(4);
        for (int i : here) {
            Region r = regions.get(i);
            double dx = x - r.x(), dz = z - r.z(), reach = r.reach();
            if (dx * dx + dz * dz <= reach * reach && r.contains(x, z)) out.add(r);
        }
        out.sort((p, q) -> Integer.compare(q.depth(), p.depth()));
        return out;
    }

    /** The innermost region at (x, z), or null. */
    public Region at(double x, double z) {
        List<Region> c = chainAt(x, z);
        return c.isEmpty() ? null : c.get(0);
    }

    /** A region's children, in placement order. */
    public List<Region> children(int index) {
        List<Region> out = new ArrayList<>();
        for (Region r : regions) if (r.parent() == index) out.add(r);
        return out;
    }

    /** The regions of a type, nearest (x, z) first. */
    public List<Region> ofType(String type, double x, double z) {
        List<Region> out = new ArrayList<>();
        for (Region r : regions) if (r.def().id().equals(type)) out.add(r);
        out.sort((p, q) -> Double.compare(Math.hypot(p.x() - x, p.z() - z), Math.hypot(q.x() - x, q.z() - z)));
        return out;
    }

    /** A digest of the whole map: two maps with the same digest are the same map (the determinism check). */
    public long digest() {
        long h = 0x9E3779B97F4A7C15L;
        for (Region r : regions) {
            h = com.seaweed.grandatlas.core.noise.GradientNoise.mix(h ^ r.def().id().hashCode() ^ ((long) r.parent() << 20) ^ r.depth());
            h = com.seaweed.grandatlas.core.noise.GradientNoise.mix(h ^ Double.doubleToLongBits(r.x()) ^ Long.rotateLeft(Double.doubleToLongBits(r.z()), 17));
            h = com.seaweed.grandatlas.core.noise.GradientNoise.mix(h ^ Double.doubleToLongBits(r.a()) ^ Long.rotateLeft(Double.doubleToLongBits(r.angle()), 29));
        }
        for (Socket s : sockets) h = com.seaweed.grandatlas.core.noise.GradientNoise.mix(h ^ s.name().hashCode() ^ Double.doubleToLongBits(s.x()) ^ Double.doubleToLongBits(s.z()));
        return h;
    }
}
