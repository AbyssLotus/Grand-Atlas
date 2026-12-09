package com.seaweed.grandatlas.core;

import com.seaweed.grandatlas.core.noise.GradientNoise;
import com.seaweed.grandatlas.core.world.WorldField;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the world's {@link TwinPeaks} stand. A meso site, but on a grid of its own (one try per
 * {@link #CELL}-block square), so a twin peak may rise over another meso site: a pond country round its
 * foot, crag towers on its hills. Each square depends only on the seed and the ground before any peaks,
 * so the peaks come out the same in any order. Thread-safe.
 *
 * <p>A peak wants room: lowland or hill country, all of it land, no macro (a plateau or massif) under it,
 * and ground that isn't already high or broken (it is a mountain of its own, not one on a range).
 */
final class TwinPeakSites {
    /** The grid. A peak's centre stays in a square's middle 40%, so nothing of it reaches the next square. */
    static final double CELL = 3072;
    private static final double MIDDLE = 0.4;
    /** The share of squares that try for one (tuned with the offline probe for one every ~5 km). */
    private static final double CHANCE = 1.0;
    private static final int TRIES = 8;
    private static final double MIN_R = 480, MAX_R = 600;
    /** The ground under it: above the shore, and not up on high country (the summit would pass 600). */
    private static final double MIN_GROUND = AtlasCore.SEA_LEVEL + 3, MAX_GROUND = 260, MAX_RELIEF = 120;
    private static final Object NONE = new Object();

    /** The ground at (x, z) with nothing of the peaks on it. */
    interface Ground {
        ColumnSample at(double x, double z);
    }

    private final long salt;
    private final WorldField world;
    private final Ground ground;
    private final ConcurrentHashMap<Long, Object> cells = new ConcurrentHashMap<>();
    /** While a square is being judged its own peak doesn't exist yet: the ground it samples has none. */
    private final ThreadLocal<boolean[]> building = ThreadLocal.withInitial(() -> new boolean[1]);

    TwinPeakSites(long seed, WorldField world, Ground ground) {
        this.salt = GradientNoise.mix(seed ^ 0x7A1D9EA5L);
        this.world = world;
        this.ground = ground;
    }

    /** The twin peaks that may reach (x, z), or null. */
    TwinPeaks at(double x, double z) {
        TwinPeaks t = cell(GradientNoise.floor(x / CELL), GradientNoise.floor(z / CELL));
        return t != null && t.reaches(x, z) ? t : null;
    }

    /** The peaks of square (i, j), or null. */
    TwinPeaks cell(int i, int j) {
        // The key mixed, so neighbouring squares spread over the table (a plain packed long collides).
        long key = GradientNoise.mix(((long) i << 32) ^ (j & 0xFFFFFFFFL));
        Object o = cells.get(key);
        if (o == null) {
            boolean[] b = building.get();
            if (b[0]) return null; // judging a square: the ground before the peaks
            b[0] = true;
            try {
                o = build(i, j);
            } finally {
                b[0] = false;
            }
            if (cells.size() > 8192) cells.clear();
            cells.putIfAbsent(key, o);
        }
        return o == NONE ? null : (TwinPeaks) o;
    }

    /** The nearest twin peaks' centre to (x, z) within {@code rings} squares, or null. */
    double[] nearest(double x, double z, int rings) {
        int ci = GradientNoise.floor(x / CELL), cj = GradientNoise.floor(z / CELL);
        double[] best = null;
        double bd = Double.MAX_VALUE;
        for (int ring = 0; ring <= rings; ring++) {
            for (int dj = -ring; dj <= ring; dj++) {
                for (int di = -ring; di <= ring; di++) {
                    if (Math.max(Math.abs(di), Math.abs(dj)) != ring) continue;
                    TwinPeaks t = cell(ci + di, cj + dj);
                    if (t == null) continue;
                    double d = Math.hypot(t.x() - x, t.z() - z);
                    if (d < bd) {
                        bd = d;
                        best = new double[] {t.x(), t.z()};
                    }
                }
            }
            // A square one ring further out can still hold a nearer centre only within a square's width.
            if (best != null && bd < ring * CELL) break;
        }
        return best;
    }

    private Object build(int i, int j) {
        long h = GradientNoise.hash(salt, i, j);
        if (unit(h, 1) >= CHANCE) return NONE;
        double r = MIN_R + (MAX_R - MIN_R) * unit(h, 2);
        double edge = (1 - MIDDLE) / 2;
        for (int t = 0; t < TRIES; t++) {
            double x = (i + edge + MIDDLE * unit(h, 10 + 2 * t)) * CELL;
            double z = (j + edge + MIDDLE * unit(h, 11 + 2 * t)) * CELL;
            double facing = facing(x, z, r);
            if (!Double.isNaN(facing)) return new TwinPeaks(x, z, r, GradientNoise.mix(h ^ (0xD1L + t)), facing);
        }
        return NONE;
    }

    /**
     * Whether (x, z) has room for a peak of radius {@code r}: NaN if not, else the way its cleft runs,
     * toward the lowest ground round it.
     */
    private double facing(double x, double z, double r) {
        if (world.at(x, z).continentalness() < 0.08) return Double.NaN; // inland, not on a coast
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        if (!fit(ground.at(x, z))) return Double.NaN;
        // Two rings: under its body, and out past its side hills, where the way in comes from.
        double best = Double.NaN, bestH = Double.MAX_VALUE;
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4;
            ColumnSample in = ground.at(x + Math.cos(a) * r * 0.7, z + Math.sin(a) * r * 0.7);
            ColumnSample out = ground.at(x + Math.cos(a) * r * 1.25, z + Math.sin(a) * r * 1.25);
            if (!fit(in) || !fit(out)) return Double.NaN;
            lo = Math.min(lo, Math.min(in.height(), out.height()));
            hi = Math.max(hi, Math.max(in.height(), out.height()));
            if (out.height() < bestH) {
                bestH = out.height();
                best = a;
            }
        }
        return hi - lo > MAX_RELIEF ? Double.NaN : best;
    }

    private static boolean fit(ColumnSample c) {
        return c.macro() == null && c.height() >= MIN_GROUND && c.height() <= MAX_GROUND && Double.isNaN(c.water());
    }

    private static double unit(long h, int k) {
        return (GradientNoise.mix(h + k * 0x9E3779B97F4A7C15L) >>> 11) * 0x1.0p-53;
    }
}
