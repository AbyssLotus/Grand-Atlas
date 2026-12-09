package com.seaweed.grandatlas.core;

import static com.seaweed.grandatlas.core.Maths.smoothstep;

import com.seaweed.grandatlas.core.noise.GradientNoise;
import java.util.ArrayList;
import java.util.List;

/**
 * Twin peaks: one mountain, a broad pyramid, split at its summit by a cleft that runs down to a path
 * through its foot (the user's marked-up references, 2026-12-07). A meso site of its own, placed by
 * {@link TwinPeakSites} on a grid apart from the other meso sites, so it may stand over one of them.
 *
 * <ul>
 *   <li>The outline is smooth: one peak whose top the cleft splits, so the lips either side are the
 *       highest points (the far one a touch higher), with shoulders lower down.</li>
 *   <li>Its faces are steep rock in strata: four to six long, nearly level cliff edges, each with a
 *       narrow walkable ledge on top, at the same heights on both sides of the cleft, so it reads as one
 *       mountain broken apart. Under each ledge's lip a shallow undercut.</li>
 *   <li>The cleft is open to the sky only as a crack; under that the {@link Sculpt} widens it in 3D: a
 *       thin crack at the top, a wide bulge in the middle, pinched between, opening at the foot onto
 *       the path, its walls stepping in and out in tiers of rock with jutting points.</li>
 *   <li>Low, rounded rocky hills to either side.</li>
 * </ul>
 *
 * The cleft runs along {@code facing}, toward the lowest ground round the mountain, so the way in is
 * from the open side and the sky shows through it from there.
 */
final class TwinPeaks {
    /** How far out from the centre, over the radius, anything of it reaches (the side hills, at most ~1.45). */
    static final double REACH = 1.5;

    private final double px, pz, pr, cx, cz, len, depth, peak;
    private final long s;
    private final double[] levels;

    /** Centred on (x, z), radius {@code r}, its cleft along the angle {@code facing} (radians, atan2 order: z over x). */
    TwinPeaks(double x, double z, double r, long seed, double facing) {
        px = x;
        pz = z;
        pr = r;
        s = seed;
        cx = Math.cos(facing);
        cz = Math.sin(facing);
        len = 0.8 * pr;
        depth = 0.5 * pr;
        peak = 370 + 30 * unit(1);
        List<Double> ls = new ArrayList<>();
        double y = 24 + 10 * unit(2);
        for (int k = 0; y < peak - 45; k++) {
            ls.add(y);
            y += 46 + 26 * unit(3 + k);
        }
        levels = ls.stream().mapToDouble(Double::doubleValue).toArray();
    }

    double x() {
        return px;
    }

    double z() {
        return pz;
    }

    double radius() {
        return pr;
    }

    /** Whether anything of it can reach (x, z). */
    boolean reaches(double x, double z) {
        double dx = x - px, dz = z - pz, rr = REACH * pr;
        return dx * dx + dz * dz < rr * rr;
    }

    // ---- the heightmap ----

    /** How far the column stands above the ground (the ground before the peaks). */
    double lift(double x, double z) {
        double ox = x - px, oz = z - pz;
        double u = -ox * cz + oz * cx, v = ox * cx + oz * cz;
        double lift = 0;
        double m = body(x, z, u, v);
        if (m > 0) {
            double t = tilt(x, z, u);
            lift = Math.max(0, strata(x, z, m + t) - t);
            // Open to the sky only as a crack: the sculpt widens it under the rock.
            if (Math.abs(u - line(v)) < slotHalf(v)) lift = 0;
        }
        // Low, rounded rocky hills to either side.
        for (int k = 0; k < 4; k++) {
            double side = k < 2 ? -1 : 1;
            double ku = side * len * (0.95 + 0.25 * unit(20 + k)), kv = (unit(30 + k) - 0.5) * 1.3 * depth;
            double kr = (0.26 + 0.1 * unit(40 + k)) * pr;
            double q = Math.hypot(u - ku, (v - kv) * 1.3) / kr * (1 + 0.15 * GradientNoise.noise2(s ^ (0xA0L + k), x / 50.0, z / 50.0));
            if (q >= 1) continue;
            double hump = (45 + 45 * unit(50 + k)) * Math.pow(1 - q * q, 1.4);
            lift = Math.max(lift, strata(x, z, hump));
        }
        return lift;
    }

    /** On the mountain itself (its rock and ledges), where the woods round its foot give way to open grass. */
    boolean onMountain(double x, double z) {
        double ox = x - px, oz = z - pz;
        double u = -ox * cz + oz * cx, v = ox * cx + oz * cz;
        return body(x, z, u, v) > 6;
    }

    /** On (or a couple of blocks from) the crack open to the sky over the cleft: sheer on purpose. */
    boolean atCrack(double x, double z) {
        double ox = x - px, oz = z - pz;
        double u = -ox * cz + oz * cx, v = ox * cx + oz * cz;
        return body(x, z, u, v) > 0 && Math.abs(u - line(v)) < slotHalf(v) + 2;
    }

    /** The smooth mountain over the ground: a pyramid whose top is on the cleft, with shoulders lower down. */
    private double body(double x, double z, double u, double v) {
        double warp = 0.05 * pr;
        double wu = u + warp * GradientNoise.noise2(s ^ 0x71L, x / (0.5 * pr), z / (0.5 * pr));
        double wv = v + warp * GradientNoise.noise2(s ^ 0x72L, x / (0.5 * pr), z / (0.5 * pr));
        double q = Math.hypot(wu / len, wv / depth);
        if (q >= 1) return 0;
        double upper = Math.max(0, 1 - q / 0.6), lower = 1 - q;
        double far = u - line(v) > 0 ? 1.04 : 1; // one lip a little higher
        double m = peak * (0.62 * upper * far + 0.38 * Math.pow(lower, 0.85));
        m += 8 * GradientNoise.noise2(s ^ 0x6AL, x / 80.0, z / 80.0) * Math.min(1, q * 3); // gentle, not spiky
        return Math.max(0, m);
    }

    /** The strata tilt a little, the same way on both sides of the cleft. */
    private double tilt(double x, double z, double u) {
        return 0.03 * u + 4 * GradientNoise.noise2(s ^ 0x6BL, x / 170.0, z / 170.0);
    }

    /** Strata: up to each level a cliff, then a narrow, nearly flat ledge (its width wanders, so ledges pinch out). */
    private double strata(double x, double z, double m) {
        if (levels.length == 0 || m < levels[0]) return m;
        int k = 0;
        while (k + 1 < levels.length && levels[k + 1] <= m) k++;
        if (k + 1 >= levels.length) return m; // over the top ledge: the summit's own slope
        double lo = levels[k], band = levels[k + 1] - lo, fr = (m - lo) / band;
        double shelf = 0.08 + 0.16 * (0.5 + 0.5 * GradientNoise.noise2(s ^ (0x90L + k), x / 55.0, z / 55.0));
        if (fr < shelf) return lo + band * 0.04 * (fr / shelf);
        return lo + band * (0.04 + 0.96 * smoothstep(shelf, 1, fr));
    }

    /** The cleft's line across the mountain: nearly straight. */
    private double line(double v) {
        return 1.5 * GradientNoise.noise2(s ^ 0x73L, v / 70.0, 0.37) + 0.7 * GradientNoise.noise2(s ^ 0x74L, v / 17.0, 1.7);
    }

    /** Half the width of the crack open to the sky. */
    private double slotHalf(double v) {
        return 2 + 1.5 * Math.abs(GradientNoise.noise2(s ^ 0x7CL, v / 9.0, 0.5));
    }

    // ---- the sculpt ----

    /** The 3D carve over this column ({@code ground}: the ground before the peaks), or null. */
    Sculpt sculpt(double x, double z, double ground) {
        double ox = x - px, oz = z - pz;
        double u = -ox * cz + oz * cx, v = ox * cx + oz * cz;
        double m = body(x, z, u, v);
        if (m <= 2) return null;
        double du = u - line(v);
        int side = du < 0 ? -1 : 1;
        double sd = Math.abs(du);
        boolean cleft = sd < 36;
        // A strata lip just above this column (a few blocks out from it): undercut it.
        double t = tilt(x, z, u), mt = m + t, notchTop = Double.NaN, notchH = 0;
        for (double level : levels) {
            if (level > mt && level - mt < 16) { // reaching out to the cliff's face, so the undercut opens
                notchTop = ground + level - t - 3;
                notchH = 3 + 3 * (0.5 + 0.5 * GradientNoise.noise2(s ^ 0x95L, x / 23.0, z / 23.0));
                break;
            }
        }
        if (!cleft && Double.isNaN(notchTop)) return null;
        double top = ground + peak * 1.05, mouth = smoothstep(0.7, 1.0, Math.abs(v) / depth);
        double bulgeAt = 0.5 + 0.08 * GradientNoise.noise2(s ^ 0x81L, v / 90.0, 0);
        double bulge = 22 * (0.7 + 0.4 * GradientNoise.noise2(s ^ 0x82L, v / 60.0, side));
        double tierH = 13 + 4 * GradientNoise.noise2(s ^ 0x83L, v / 50.0, side * 2.0);
        double tierShift = 7 * GradientNoise.noise2(s ^ 0x84L, v / 40.0, side);
        double fNotchTop = notchTop, fNotchH = notchH, fv = v, fsd = sd;
        int fside = side;
        return (bx, by, bz) -> {
            double out = Double.POSITIVE_INFINITY;
            if (cleft && by > ground + 0.5 && by < top) {
                double h = by - ground, tt = h / peak;
                // Open at the foot, a bulge in the middle, pinched between, a crack at the top.
                double w = 4 + 13 * bump(tt, 0.06, 0.1) + bulge * bump(tt, bulgeAt, 0.16) + 8 * bump(tt, 0.8, 0.06);
                // The wall steps in and out in tiers of rock, and here and there a point juts out into the gap.
                double tier = Math.floor((h + tierShift) / tierH);
                w += 6 * GradientNoise.noise2(s ^ (0x85L + fside), tier * 1.37, fv / 13.0);
                w -= 7 * Math.max(0, GradientNoise.noise2(s ^ (0x87L + fside), tier * 2.1, fv / 25.0) - 0.25) / 0.75;
                w = Math.max(1.5, w);
                w += 1.3 * GradientNoise.noise3(s ^ 0x86L, bx / 5.0, by / 5.0, bz / 5.0); // chips
                w += 14 * mouth * Math.max(0, 1 - tt * 1.5); // the mouths open out
                out = (fsd - w) * 0.9;
            }
            if (by <= fNotchTop && by > fNotchTop - fNotchH) out = Math.min(out, -1);
            return out;
        };
    }

    private static double bump(double t, double at, double width) {
        double d = (t - at) / width;
        return Math.exp(-d * d);
    }

    private double unit(int k) {
        return (GradientNoise.hash(s, k, 3) >>> 11) * 0x1.0p-53;
    }
}
