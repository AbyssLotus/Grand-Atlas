package com.seaweed.grandatlas.core.region;

import com.seaweed.grandatlas.core.Floor;
import com.seaweed.grandatlas.core.FloorSpec;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;
import com.seaweed.grandatlas.core.theme.ThemeField;

/**
 * Builds a dimension's region map (docs/REGIONS_PLAN.md, REG-1 to REG-5): the land sampled once on a
 * 16-block grid, then the guaranteed regions (largest first, each at the best spot its land rules
 * allow), then the fill up to the density, then every region's children inside it, to the depth limit.
 * Same floor, spec, seed and land: the same map, on every machine (one seeded random, used in a fixed
 * order; the land is sampled in parallel but stored by position).
 *
 * <p>Floors only for now; an endless world gets an empty map (regions per area there are phase R4).
 */
public final class RegionPlacer {
    private RegionPlacer() {}

    /**
     * The land at one grid point, as the probe reports it (slope is filled in here). {@code taken}: something
     * else of Grand Atlas's already stands there (a meso site, a set piece), so no region goes on it.
     */
    public record Sample(double height, boolean wet, int biome, double slope, boolean taken) {
        public Sample(double height, boolean wet, int biome, double slope) {
            this(height, wet, biome, slope, false);
        }
    }

    /** Reports the land at a column: height of the ground, whether water stands over it, its biome's number. */
    public interface Probe {
        Sample sample(int x, int z);
    }

    static final int GRID = 16;
    /** A footprint fits its land where at least this share of its test points pass. */
    static final double FIT = 0.6;

    /** A bounded floor's whole map, in one go. */
    public static RegionMap build(Floor floor, RegionsSpec spec, long seed, Probe probe) {
        return build(floor, spec, seed, probe, null);
    }

    public static RegionMap build(Floor floor, RegionsSpec spec, long seed, Probe probe, ThemeField themes) {
        if (spec.isEmpty() || !floor.bounded()) return RegionMap.EMPTY;
        double r = floor.radius() * 1.06 + 16;
        return new RegionPlacer.Run(floor, spec, seed, probe, themes, floor.centerX() - r, floor.centerZ() - r, 2 * r,
                Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0, 0).run();
    }

    /**
     * One area of an endless world's map (docs/REGIONS_PLAN.md, D1): the square {@code size} blocks wide
     * at area (i, j). Every region keeps {@code margin} blocks inside the square, so areas never need
     * their neighbours: the same area comes out the same whichever is built first.
     */
    public static RegionMap buildArea(Floor floor, RegionsSpec spec, long seed, Probe probe, int i, int j, int size, int margin) {
        return buildArea(floor, spec, seed, probe, null, i, j, size, margin);
    }

    /** As above, with the world's themes weighting the fill (docs/THEMES.md). */
    public static RegionMap buildArea(Floor floor, RegionsSpec spec, long seed, Probe probe, ThemeField themes, int i, int j, int size, int margin) {
        if (spec.isEmpty()) return RegionMap.EMPTY;
        double x0 = (double) i * size, z0 = (double) j * size;
        long areaSeed = com.seaweed.grandatlas.core.noise.GradientNoise.hash(seed, i, j);
        return new RegionPlacer.Run(floor, spec, areaSeed, probe, themes, x0, z0, size, x0 + margin, z0 + margin, x0 + size - margin, z0 + size - margin, i, j).run();
    }

    private static final class Run {
        final Floor floor;
        final RegionsSpec spec;
        final Probe probe;
        final SplittableRandom rnd;
        final List<Region> placed = new ArrayList<>();
        final List<RegionMap.Socket> sockets = new ArrayList<>();
        final List<String> notes = new ArrayList<>();
        // the grid
        final int n, x0, z0;
        final double[] height, slope;
        final boolean[] wet, valid;
        final int[] biome;
        final int[] validCells;
        /** Where footprints must stay (an endless world's area, less its margin); unbounded on a floor. */
        final double minX, minZ, maxX, maxZ;
        final int areaI, areaJ;
        /** The world's themes (null for none), and the one holding this area's middle, with its pull there. */
        final ThemeField themes;
        ThemeField.Hit areaTheme;

        Run(Floor floor, RegionsSpec spec, long seed, Probe probe, ThemeField themes, double boxX, double boxZ, double boxSize,
            double minX, double minZ, double maxX, double maxZ, int areaI, int areaJ) {
            this.themes = themes;
            this.floor = floor;
            this.spec = spec;
            this.probe = probe;
            this.rnd = new SplittableRandom(com.seaweed.grandatlas.core.noise.GradientNoise.mix(seed ^ 0x5E610A5L));
            this.minX = minX;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxZ = maxZ;
            this.areaI = areaI;
            this.areaJ = areaJ;
            this.n = (int) Math.ceil(boxSize / GRID) + 1;
            this.x0 = (int) Math.floor(boxX);
            this.z0 = (int) Math.floor(boxZ);
            height = new double[n * n];
            slope = new double[n * n];
            wet = new boolean[n * n];
            valid = new boolean[n * n];
            biome = new int[n * n];
            IntStream.range(0, n * n).parallel().forEach(k -> {
                int x = x0 + (k % n) * GRID, z = z0 + (k / n) * GRID;
                if (floor.edge(x, z) < floor.reach() + 8 || x < minX || z < minZ || x > maxX || z > maxZ) {
                    height[k] = Double.NaN;
                    return;
                }
                Sample s = probe.sample(x, z);
                height[k] = s.height();
                wet[k] = s.wet();
                biome[k] = s.biome();
                // Open sea is not land for a region (rivers and lakes are: wet land).
                valid[k] = !(s.wet() && s.height() < com.seaweed.grandatlas.core.AtlasCore.SEA_LEVEL - 1) && !s.taken();
            });
            List<Integer> cells = new ArrayList<>();
            for (int k = 0; k < n * n; k++) {
                if (!valid[k]) continue;
                int i = k % n, j = k / n;
                double sx = Math.max(diff(k, i, j, 1, 0), diff(k, i, j, -1, 0)), sz = Math.max(diff(k, i, j, 0, 1), diff(k, i, j, 0, -1));
                slope[k] = Math.max(sx, sz) / GRID;
                cells.add(k);
            }
            validCells = cells.stream().mapToInt(Integer::intValue).toArray();
        }

        private double diff(int k, int i, int j, int di, int dj) {
            int ii = i + di, jj = j + dj;
            if (ii < 0 || jj < 0 || ii >= n || jj >= n) return 0;
            int kk = jj * n + ii;
            return valid[kk] ? Math.abs(height[kk] - height[k]) : 0;
        }

        private int cellAt(double x, double z) {
            int i = (int) Math.round((x - x0) / GRID), j = (int) Math.round((z - z0) / GRID);
            if (i < 0 || j < 0 || i >= n || j >= n) return -1;
            int k = j * n + i;
            return valid[k] ? k : -1;
        }

        private Sample sampleAt(int k) {
            return new Sample(height[k], wet[k], biome[k], slope[k]);
        }

        RegionMap run() {
            // No land to sample here (all sea, or past the rim): nothing to place.
            if (validCells.length == 0) return new RegionMap(List.of(), List.of(), List.of(), areaI, areaJ);
            // Guarantees, largest first (REG-2).
            List<RegionsSpec.Count> wanted = new ArrayList<>(spec.guaranteed());
            wanted.sort((p, q) -> Double.compare(size(q.region()), size(p.region())));
            for (RegionsSpec.Count c : wanted) {
                RegionDef def = spec.defs().get(c.region());
                if (def == null) {
                    notes.add("guaranteed region " + c.region() + " is not a known region type: skipped");
                    continue;
                }
                for (int i = 0; i < c.count(); i++) {
                    // On a floor a guarantee always appears (closest fit if need be); in an endless world's
                    // area it appears where its land fits, and a mostly-sea area simply goes without.
                    Region r = place(def, null, endless() ? false : true, 160);
                    if (r == null && endless()) continue;
                    if (r == null) notes.add("guaranteed region " + def.id() + " (" + (i + 1) + " of " + c.count() + ") found no room on the floor");
                    else if (r.closest()) notes.add("guaranteed region " + def.id() + " at " + (int) r.x() + " " + (int) r.z() + ": no spot fitted its land, used the closest fit");
                }
            }
            // Fill up to the density (REG-3). Inside a theme (docs/THEMES.md) the fill is weighted for it, and
            // denser by its region density.
            double land = (double) validCells.length * GRID * GRID, covered = 0;
            for (Region r : placed) if (r.depth() == 0) covered += Math.PI * r.a() * r.b();
            if (themes != null && endless()) {
                ThemeField.Hit h = themes.at((minX + maxX) / 2, (minZ + maxZ) / 2);
                areaTheme = h != null && h.weight() >= 0.5 ? h : null;
            }
            double density = spec.density();
            if (areaTheme != null) density *= 1 + (areaTheme.theme().def().regionDensity() - 1) * areaTheme.weight();
            density = Math.min(0.9, density);
            double total = 0;
            for (RegionsSpec.Weighted w : spec.fill()) if (spec.defs().containsKey(w.region())) total += weight(w);
            int misses = 0;
            // Stops once the density is reached, or after 30 misses in a row (each the best of 64 spots).
            while (total > 0 && covered < density * land && misses < 30) {
                RegionDef def = pick(total);
                Region r = def == null ? null : place(def, null, false, 64);
                if (r == null) {
                    misses++;
                    continue;
                }
                misses = 0;
                covered += Math.PI * r.a() * r.b();
            }
            for (RegionsSpec.Weighted w : spec.fill()) {
                if (!spec.defs().containsKey(w.region())) notes.add("fill region " + w.region() + " is not a known region type: skipped");
            }
            if (total > 0 && covered < density * land && areaTheme == null) {
                StringBuilder share = new StringBuilder();
                for (RegionsSpec.Weighted w : spec.fill()) {
                    RegionDef d = spec.defs().get(w.region());
                    if (d == null) continue;
                    int ok = 0;
                    for (int k : validCells) if (d.land().fits(sampleAt(k))) ok++;
                    share.append(String.format("%s%s %.0f%%", share.length() == 0 ? "" : ", ", d.id(), 100.0 * ok / validCells.length));
                }
                notes.add(String.format("fill stopped at %.0f%% of the land (density asks %.0f%%): no more spots fitted. Land each fill type accepts: %s",
                        100 * covered / land, 100 * spec.density(), share));
            }
            // Children, parents first (REG-4): the list grows as it is walked.
            for (int p = 0; p < placed.size(); p++) {
                Region parent = placed.get(p);
                if (parent.depth() >= spec.maxDepth()) continue;
                for (RegionDef.Child c : parent.def().children()) {
                    RegionDef def = spec.defs().get(c.region());
                    if (def == null) {
                        notes.add(parent.def().id() + " names child " + c.region() + ", not a known region type: skipped");
                        continue;
                    }
                    int count = c.min() + (c.max() > c.min() ? rnd.nextInt(c.max() - c.min() + 1) : 0);
                    for (int i = 0; i < count; i++) {
                        if (c.chance() < 1 && rnd.nextDouble() >= c.chance()) continue;
                        place(def, parent, false, 48);
                    }
                }
            }
            for (Region r : placed) placeSockets(r);
            return new RegionMap(placed, sockets, notes, areaI, areaJ);
        }

        /** True for an endless world's area (a floor's map has no area bounds). */
        private boolean endless() {
            return minX != Double.NEGATIVE_INFINITY;
        }

        private double size(String id) {
            RegionDef d = spec.defs().get(id);
            return d == null ? 0 : d.maxSize();
        }

        /** A fill entry's weight here: its own, times its type's weight for this area's theme. */
        private double weight(RegionsSpec.Weighted w) {
            RegionDef d = spec.defs().get(w.region());
            if (d == null) return 0;
            return Math.max(0, w.weight()) * d.themeWeight(areaTheme == null ? null : areaTheme.theme().def().id());
        }

        /** For a type that only appears in its themes: whether a spot lies well inside one of them. */
        private boolean inItsTheme(RegionDef def, double x, double z) {
            if (!def.themeOnly()) return true;
            if (themes == null) return false;
            ThemeField.Hit h = themes.at(x, z);
            return h != null && h.weight() >= 0.3 && def.themes().getOrDefault(h.theme().def().id(), 0.0) > 0;
        }

        private RegionDef pick(double total) {
            double t = rnd.nextDouble() * total;
            for (RegionsSpec.Weighted w : spec.fill()) {
                if (!spec.defs().containsKey(w.region())) continue;
                double wt = weight(w);
                t -= wt;
                if (wt > 0 && t <= 0) return spec.defs().get(w.region());
            }
            return null;
        }

        /**
         * Places one region of a type, inside {@code parent} (or anywhere on the floor), at the best of
         * {@code tries} candidate spots. A guarantee takes the closest fit when nothing fits its land.
         */
        private Region place(RegionDef def, Region parent, boolean guarantee, int tries) {
            int depth = parent == null ? 0 : parent.depth() + 1;
            if (def.onPad() >= 0) return onPad(def, parent, depth);
            double bestScore = -1;
            double[] best = null;
            long bestSeed = 0;
            for (int t = 0; t < tries; t++) {
                double length = lerp(rnd.nextDouble(), def.minSize(), def.maxSize());
                double aspect = lerp(rnd.nextDouble(), def.minAspect(), def.maxAspect());
                double a = length / 2, b = Math.max(2, a * aspect);
                double angle = rnd.nextDouble() * Math.PI;
                long seed = rnd.nextLong();
                double x, z;
                if (parent == null) {
                    int k = validCells[rnd.nextInt(validCells.length)];
                    x = x0 + (k % n) * GRID + (rnd.nextDouble() - 0.5) * GRID;
                    z = z0 + (k / n) * GRID + (rnd.nextDouble() - 0.5) * GRID;
                } else {
                    // A point inside the parent, away from its edge by the child's own size.
                    double ang = rnd.nextDouble() * 2 * Math.PI, rad = Math.sqrt(rnd.nextDouble());
                    double u = rad * Math.cos(ang) * parent.a(), v = rad * Math.sin(ang) * parent.b();
                    double c = Math.cos(parent.angle()), s = Math.sin(parent.angle());
                    x = parent.x() + u * c - v * s;
                    z = parent.z() + u * s + v * c;
                }
                Region cand = new Region(placed.size(), def, parent == null ? -1 : parent.index(), depth, x, z, a, b, angle, seed, false);
                if (!clear(cand, parent)) continue;
                if (parent == null && !inItsTheme(def, x, z)) continue;
                double score = fit(cand);
                if (score > bestScore) {
                    bestScore = score;
                    best = new double[] {x, z, a, b, angle};
                    bestSeed = seed;
                }
            }
            if (best == null) return null;
            boolean closest = bestScore < FIT;
            if (closest && !guarantee) return null;
            Region r = new Region(placed.size(), def, parent == null ? -1 : parent.index(), depth, best[0], best[1], best[2], best[3], best[4],
                    bestSeed, closest);
            placed.add(r);
            return r;
        }

        /** A region sitting on a floor pad: centred on it, sized to its type. */
        private Region onPad(RegionDef def, Region parent, int depth) {
            List<FloorSpec.Pad> pads = floor.pads();
            if (def.onPad() >= pads.size()) {
                notes.add(def.id() + " sits on pad " + def.onPad() + ", but the floor has " + pads.size() + " pads: skipped");
                return null;
            }
            for (Region r : placed) {
                if (r.def().onPad() == def.onPad() && r.def() == def) return null; // one per pad
            }
            FloorSpec.Pad p = pads.get(def.onPad());
            double length = lerp(0.5, def.minSize(), def.maxSize()), a = length / 2, b = Math.max(2, a * lerp(0.5, def.minAspect(), def.maxAspect()));
            Region r = new Region(placed.size(), def, parent == null ? -1 : parent.index(), depth, p.x(), p.z(), a, b, 0, rnd.nextLong(), false);
            placed.add(r);
            return r;
        }

        /** Off the rim and lip, off pads (but its own), inside its parent, and clear of the regions it may not overlap (REG-5). */
        private boolean clear(Region c, Region parent) {
            double reach = c.reach();
            double[][] ring = ring(c, 0);
            if (floor.edge(c.x(), c.z()) < floor.reach() + 16 + reach * 0.5) return false;
            for (double[] p : ring) {
                if (floor.edge(p[0], p[1]) < floor.reach() + 8) return false;
                if (p[0] < minX || p[1] < minZ || p[0] > maxX || p[1] > maxZ) return false; // inside its area
            }
            List<FloorSpec.Pad> pads = floor.pads();
            for (int i = 0; i < pads.size(); i++) {
                FloorSpec.Pad p = pads.get(i);
                if (parent != null && parent.def().onPad() == i) continue; // a pad region's children stand on it
                if (Math.hypot(c.x() - p.x(), c.z() - p.z()) < p.radius() + p.blend() + reach + 8) return false;
            }
            if (parent != null) {
                if (parent.inside(c.x(), c.z()) > 0.85) return false;
                for (double[] p : ring) if (parent.inside(p[0], p[1]) > 0.95) return false;
            }
            if (c.def().overlap() == RegionDef.Overlap.ANY) return true;
            double sp = spec.spacing();
            double[][] wide = ring(c, sp);
            for (Region o : placed) {
                if (o.depth() != c.depth() || o.parent() != c.parent() || o.def().overlap() == RegionDef.Overlap.ANY) continue;
                if (Math.hypot(o.x() - c.x(), o.z() - c.z()) > o.reach() + reach + sp) continue;
                if (o.inside(c.x(), c.z()) <= 1 || c.inside(o.x(), o.z()) <= 1) return false;
                for (double[] p : wide) if (o.inside(p[0], p[1]) <= 1) return false;
                for (double[] p : ring(o, sp)) if (c.inside(p[0], p[1]) <= 1) return false;
            }
            return true;
        }

        /** 16 points round a footprint's edge, pushed {@code out} blocks further. */
        private static double[][] ring(Region r, double out) {
            double[][] pts = new double[16][];
            double c = Math.cos(r.angle()), s = Math.sin(r.angle());
            for (int k = 0; k < 16; k++) {
                double t = k * Math.PI / 8, u = Math.cos(t), v = Math.sin(t);
                double wob = 1 + Region.WOBBLE * com.seaweed.grandatlas.core.noise.GradientNoise.noise2(r.seed(), 1.7 * u, 1.7 * v);
                double lu = u * (r.a() * wob + out), lv = v * (r.b() * wob + out);
                pts[k] = new double[] {r.x() + lu * c - lv * s, r.z() + lu * s + lv * c};
            }
            return pts;
        }

        /** The share of a footprint's test points whose land fits its type (REG-6). */
        private double fit(Region r) {
            RegionDef.Land land = r.def().land();
            if (land == RegionDef.Land.ANY) return 1;
            int pass = 0, all = 0;
            boolean anyWet = false;
            double c = Math.cos(r.angle()), s = Math.sin(r.angle());
            for (int k = 0; k < 17; k++) {
                double f = k == 0 ? 0 : k <= 8 ? 0.45 : 0.85, t = k * Math.PI / 4 + (k > 8 ? Math.PI / 8 : 0);
                double lu = Math.cos(t) * r.a() * f, lv = Math.sin(t) * r.b() * f;
                int cell = cellAt(r.x() + lu * c - lv * s, r.z() + lu * s + lv * c);
                all++;
                if (cell < 0) continue; // sea or off the land: a point that fails
                Sample sm = sampleAt(cell);
                anyWet |= sm.wet();
                if (land.fits(sm)) pass++;
            }
            if (all == 0) return 0;
            double score = (double) pass / all;
            if (land.water() == RegionDef.Land.Water.NEAR && !anyWet) score *= 0.5;
            return score;
        }

        /** Each socket of a region: its centre, or the levellest dry spot inside it. */
        private void placeSockets(Region r) {
            for (RegionDef.SocketDef sd : r.def().sockets()) {
                SplittableRandom sr = new SplittableRandom(r.seed() ^ sd.name().hashCode());
                for (int i = 0; i < Math.max(1, sd.count()); i++) {
                    if (sd.on().equals("center")) {
                        sockets.add(new RegionMap.Socket(sd.name(), sd.on(), r.x(), r.z(), r.index()));
                        continue;
                    }
                    double bx = r.x(), bz = r.z(), bestSlope = Double.MAX_VALUE;
                    double c = Math.cos(r.angle()), s = Math.sin(r.angle());
                    for (int t = 0; t < 32; t++) {
                        double ang = sr.nextDouble() * 2 * Math.PI, rad = 0.8 * Math.sqrt(sr.nextDouble());
                        double lu = Math.cos(ang) * rad * r.a(), lv = Math.sin(ang) * rad * r.b();
                        double x = r.x() + lu * c - lv * s, z = r.z() + lu * s + lv * c;
                        boolean apart = true;
                        for (RegionMap.Socket o : sockets) apart &= Math.hypot(o.x() - x, o.z() - z) >= 8;
                        int cell = cellAt(x, z);
                        if (!apart || cell < 0 || wet[cell]) continue;
                        if (slope[cell] < bestSlope) {
                            bestSlope = slope[cell];
                            bx = x;
                            bz = z;
                        }
                    }
                    sockets.add(new RegionMap.Socket(sd.name(), sd.on(), bx, bz, r.index()));
                }
            }
        }

        private static double lerp(double t, double a, double b) {
            return a + (b - a) * t;
        }
    }
}
