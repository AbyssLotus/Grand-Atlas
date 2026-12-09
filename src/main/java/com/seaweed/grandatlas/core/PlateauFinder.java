package com.seaweed.grandatlas.core;

import com.seaweed.grandatlas.core.macro.Macro;
import com.seaweed.grandatlas.core.macro.MacroSite;
import com.seaweed.grandatlas.core.macro.Wall;

/**
 * Finds a Great Plateau's edge and the waterfalls off it, for {@code /grandatlas locate plateau_edge} and
 * {@code plateau_waterfall}. The plateau's rim is wherever a column sits on its wall ({@link ColumnSample#wall});
 * a waterfall is river or lake water at the top of the wall with the wall's foot well below.
 *
 * <p>Rays run out from the plateau's centre (72 to find the wall, then one every few blocks along it), so a
 * plateau is searched in a second or two however far round its rim the answer lies.
 */
public final class PlateauFinder {
    private PlateauFinder() {}

    /** A spot on the rim: where to stand on top, the foot's height below, and the plateau it belongs to. */
    public record Edge(int x, int y, int z, int foot, MacroSite site) {}

    /** A fall off the rim: its top (the water's edge at the lip), the drop to the foot, and the plateau. */
    public record Fall(int x, int y, int z, int drop, MacroSite site) {}

    /** The nearest point of the nearest Great Plateau's rim to (px, pz), or null with none within ~100 km. */
    public static Edge edge(AtlasCore core, double px, double pz) {
        MacroSite site = plateau(core, px, pz);
        if (site == null) return null;
        Edge best = null;
        double bestD = Double.MAX_VALUE;
        double[] wallR = wallRadii(core, site, 72);
        // Finer rays round the side facing the player, where the nearest edge is.
        for (int k = 0; k < 360; k++) {
            double a = k * Math.PI / 180;
            double r0 = interp(wallR, a);
            if (Double.isNaN(r0)) continue;
            double cx = site.x() + Math.cos(a) * r0, cz = site.z() + Math.sin(a) * r0;
            if (Math.hypot(cx - px, cz - pz) > bestD + 200) continue;
            Edge e = rimAt(core, site, a, r0);
            if (e == null) continue;
            double d = Math.hypot(e.x() - px, e.z() - pz);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    /**
     * The nearest waterfall off a Great Plateau's rim to (px, pz): the nearest plateau's falls first, then the
     * next plateaus out (up to {@code maxPlateaus}). Null if none of them has one.
     */
    public static Fall waterfall(AtlasCore core, double px, double pz, int maxPlateaus) {
        java.util.Set<Long> seen = new java.util.HashSet<>();
        java.util.List<MacroSite> queue = new java.util.ArrayList<>();
        MacroSite first = plateau(core, px, pz);
        if (first == null) return null;
        queue.add(first);
        Fall best = null;
        double bestD = Double.MAX_VALUE;
        for (int q = 0; q < queue.size() && q < maxPlateaus; q++) {
            MacroSite site = queue.get(q);
            if (!seen.add(site.seed())) continue;
            if (Math.hypot(site.x() - px, site.z() - pz) - site.radius() * 1.6 > bestD) continue;
            Fall f = fallOn(core, site, px, pz);
            if (f != null) {
                double d = Math.hypot(f.x() - px, f.z() - pz);
                if (d < bestD) {
                    bestD = d;
                    best = f;
                }
            }
            if (best == null) {
                // The next plateaus out: the nearest one to points past this one's far side.
                for (int k = 0; k < 8; k++) {
                    double a = k * Math.PI / 4, far = Math.hypot(site.x() - px, site.z() - pz) + site.radius() * 2.5;
                    MacroSite next = plateau(core, px + Math.cos(a) * far, pz + Math.sin(a) * far);
                    if (next != null && !seen.contains(next.seed()) && queue.stream().noneMatch(s -> s.seed() == next.seed())) queue.add(next);
                }
                queue.subList(q + 1, queue.size()).sort(java.util.Comparator.comparingDouble(s -> Math.hypot(s.x() - px, s.z() - pz)));
            }
        }
        return best;
    }

    private static MacroSite plateau(AtlasCore core, double x, double z) {
        Macro kind = core.macro("great_plateau");
        return kind == null ? null : core.findMacro(kind, x, z);
    }

    /** For each of n bearings, how far out from the centre the wall's middle stands (NaN where no wall is found). */
    private static double[] wallRadii(AtlasCore core, MacroSite site, int n) {
        double[] out = new double[n];
        for (int k = 0; k < n; k++) {
            double a = k * 2 * Math.PI / n;
            out[k] = Double.NaN;
            for (double r = site.radius() * 0.3; r < site.radius() * 1.8; r += 8) {
                Wall w = core.column((int) Math.floor(site.x() + Math.cos(a) * r), (int) Math.floor(site.z() + Math.sin(a) * r)).wall();
                if (w != null && w.dist() <= 0) {
                    out[k] = r + w.dist(); // the wall's middle, give or take
                    break;
                }
            }
        }
        return out;
    }

    private static double interp(double[] radii, double a) {
        int n = radii.length;
        double f = (a / (2 * Math.PI) * n) % n;
        int i = (int) Math.floor(f);
        double r0 = radii[i], r1 = radii[(i + 1) % n];
        if (Double.isNaN(r0)) return r1;
        if (Double.isNaN(r1)) return r0;
        return r0 + (r1 - r0) * (f - i);
    }

    /** The rim along bearing a near radius r0: a spot just inside the wall's top, or null where the ray finds no wall. */
    private static Edge rimAt(AtlasCore core, MacroSite site, double a, double r0) {
        double ca = Math.cos(a), sa = Math.sin(a);
        for (double r = r0 - 60; r < r0 + 60; r += 2) {
            int x = (int) Math.floor(site.x() + ca * r), z = (int) Math.floor(site.z() + sa * r);
            Wall w = core.column(x, z).wall();
            if (w == null || w.dist() > 0) continue;
            // The first column past the wall's middle: step back to the top of the cliff, 3 blocks in from its edge.
            double top = r + w.dist() - w.width() / 2 - 3;
            int tx = (int) Math.floor(site.x() + ca * top), tz = (int) Math.floor(site.z() + sa * top);
            ColumnSample c = core.column(tx, tz);
            // A real cliff top: dry, and well over the foot (not a ramp's foot or a low stretch of shore).
            if (!Double.isNaN(c.water()) || c.surfaceY() < w.low() + 20 || c.wall() == null && c.surfaceY() < w.high() - 12) return null;
            return new Edge(tx, c.surfaceY() + 1, tz, (int) Math.round(w.low()), site);
        }
        return null;
    }

    /** The waterfall nearest (px, pz) on this plateau's rim, or null. */
    private static Fall fallOn(AtlasCore core, MacroSite site, double px, double pz) {
        double[] wallR = wallRadii(core, site, 72);
        Fall best = null;
        double bestD = Double.MAX_VALUE;
        double perimeter = 2 * Math.PI * site.radius();
        int n = (int) Math.max(360, Math.min(4000, perimeter / 4)); // a ray every ~4 blocks of rim
        for (int k = 0; k < n; k++) {
            double a = k * 2 * Math.PI / n, r0 = interp(wallR, a);
            if (Double.isNaN(r0)) continue;
            double ca = Math.cos(a), sa = Math.sin(a);
            // The outermost water at the top of the wall, searching in from just past its middle: it must reach
            // the lip (a lake 40 blocks back from the edge is not a fall).
            ColumnSample mid = core.column((int) Math.floor(site.x() + ca * r0), (int) Math.floor(site.z() + sa * r0));
            double half = mid.wall() != null ? mid.wall().width() / 2 : 17;
            if (half > 22) continue; // a ramp, not a cliff
            for (double r = r0 + 4; r >= r0 - half - 10; r -= 2) {
                int x = (int) Math.floor(site.x() + ca * r), z = (int) Math.floor(site.z() + sa * r);
                ColumnSample c = core.column(x, z);
                if (Double.isNaN(c.water()) || c.isOcean()) continue;
                // ... right at the brink: the ground drops 15 or more within 6 blocks of it (a pool on the top
                // with dry ground between it and the edge is not a fall).
                boolean brink = false;
                for (double ro = r + 1; ro <= r + 6; ro += 1) {
                    ColumnSample h = core.column((int) Math.floor(site.x() + ca * ro), (int) Math.floor(site.z() + sa * ro));
                    if (h.surfaceY() < c.water() - 15) {
                        brink = true;
                        break;
                    }
                }
                if (!brink) break;
                // ... falling to water well below: the river (or lake) at the cliff's foot, out past the wall and
                // up to 12 blocks either side of the ray (a pool on a ramp's slope was taken for a fall).
                int drop = 0;
                for (double ro = r0 + half; ro <= r0 + half + 60 && drop == 0; ro += 3) {
                    for (double side = -12; side <= 12; side += 4) {
                        int ox = (int) Math.floor(site.x() + ca * ro - sa * side), oz = (int) Math.floor(site.z() + sa * ro + ca * side);
                        ColumnSample o = core.column(ox, oz);
                        if (!Double.isNaN(o.water()) && c.water() - o.water() >= 20) {
                            drop = (int) Math.round(c.water() - o.water());
                            break;
                        }
                    }
                }
                if (drop == 0) break;
                double d = Math.hypot(x - px, z - pz);
                if (d < bestD) {
                    bestD = d;
                    best = new Fall(x, (int) Math.ceil(c.water()) + 1, z, drop, site);
                }
                break;
            }
        }
        return best;
    }
}
