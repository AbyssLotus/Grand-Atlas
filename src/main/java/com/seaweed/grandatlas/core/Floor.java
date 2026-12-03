package com.seaweed.grandatlas.core;

import static com.seaweed.grandatlas.core.Maths.clamp;
import static com.seaweed.grandatlas.core.Maths.smoothstep;

import com.seaweed.grandatlas.core.noise.GradientNoise;
import java.util.List;
import java.util.function.DoubleBinaryOperator;

/**
 * A {@link FloorSpec} bound to its core (docs/FLOOR_API.md): the shape of a bounded world, worked
 * out per column.
 *
 * <p><b>The disc.</b> Its rim wobbles a little with the angle and frays at a smaller scale, so it
 * never reads as a drawn circle. Measured from the rim inward ({@link #edge}):
 * <ul>
 *   <li><b>the lip</b>, a band {@link #LIP} wide just inside the falloff: the ground is lifted out of
 *       any river, lake or sea that reaches it, so water never comes near the drop. A river running
 *       out toward the rim ends against rising ground, as against a dam;</li>
 *   <li><b>the falloff</b>, the outermost {@code falloff} blocks: the ground rounds over like the
 *       shoulder of a hill, down to {@code rimY} at the rim. No water, no meso sites here;</li>
 *   <li><b>the underside</b>: under the rim the island is a few blocks thick; inward it deepens as a
 *       rough bowl, lumpy and hung with points of rock, to {@code undersideDepth} under the rim, and
 *       stops at the world's floor;</li>
 *   <li>outside the rim: air, from the top of the world to the bottom.</li>
 * </ul>
 * The river network sees the lip and falloff as a wall, so it routes its rivers inward to lakes
 * and away from the edge (the terrain before rivers, {@link AtlasCore#sampleBase}, is lifted there).
 *
 * <p><b>Pads.</b> Level ground for a landmark, blending out over its {@code blend} band. The river
 * network sees each pad as a mound and goes round it; set pieces, caverns and sky isles keep clear.
 *
 * <p>For an ordinary world ({@link FloorSpec#NONE}) {@link #active} is false and nothing here is asked.
 */
public final class Floor {
    /** Width of the lip: the band inside the falloff where the ground rises out of the water. */
    public static final double LIP = 48;
    /** Blocks above the underside where nothing may open: caves there are filled. */
    public static final double SHELL = 10;
    /** The core seed fork for the rim's noise (far from every other fork). */
    private static final long FORK = 0xF100;

    private final FloorSpec spec;
    private final boolean bounded, active;
    private final long noise;
    private final double cx, cz, radius, falloff, rimY, depth, width;
    private final List<FloorSpec.Pad> pads;
    /** Each pad's level once resolved (the natural ground where the spec gives none). */
    private volatile double[] padY;

    Floor(FloorSpec spec, long seed) {
        this.spec = spec;
        this.bounded = spec.bounded() && spec.radius() > 0;
        this.pads = spec.pads();
        this.active = bounded || !pads.isEmpty();
        this.noise = GradientNoise.fork(seed, FORK);
        this.cx = spec.centerX();
        this.cz = spec.centerZ();
        this.radius = spec.radius();
        this.falloff = Math.max(8, spec.falloff());
        this.rimY = spec.rimY();
        this.depth = spec.undersideDepth();
        this.width = Double.isNaN(spec.undersideWidth()) ? 0.55 * spec.radius() : Math.max(16, spec.undersideWidth());
    }

    public FloorSpec spec() {
        return spec;
    }

    /** False for an ordinary world: no shape, no pads. Check this before anything else here. */
    public boolean active() {
        return active;
    }

    /** True if the world is a disc. */
    public boolean bounded() {
        return bounded;
    }

    public double centerX() {
        return cx;
    }

    public double centerZ() {
        return cz;
    }

    public double radius() {
        return radius;
    }

    public double falloff() {
        return falloff;
    }

    public double rimY() {
        return rimY;
    }

    // ---- the disc

    /** Blocks inside the rim (negative outside it); a huge number for an unbounded world. */
    public double edge(double x, double z) {
        if (!bounded) return Double.MAX_VALUE;
        double dx = x - cx, dz = z - cz, d = Math.sqrt(dx * dx + dz * dz);
        double ux = d > 1e-6 ? dx / d : 1, uz = d > 1e-6 ? dz / d : 0;
        // Wobble sampled on a circle (no seam), in proportion to the size; fray in blocks.
        double wobble = 0.035 * GradientNoise.noise2(noise, 1.6 * ux, 1.6 * uz) + 0.015 * GradientNoise.noise2(noise ^ 0x11L, 5 * ux, 5 * uz);
        double fray = 7 * GradientNoise.noise2(noise ^ 0x22L, x / 48.0, z / 48.0) + 3 * GradientNoise.noise2(noise ^ 0x23L, x / 14.0, z / 14.0);
        return radius * (1 + wobble) + fray - d;
    }

    /** True outside the rim: nothing but air there. */
    public boolean outside(double x, double z) {
        return bounded && edge(x, z) < 0;
    }

    /** How far the lip's lift reaches in from the rim: the falloff and the lip. */
    public double reach() {
        return falloff + LIP;
    }

    /**
     * The ground lifted out of the water and rounded off toward the rim, for a column {@code e}
     * blocks inside it (0 < e < {@link #reach}). {@code water} is the water over it (NaN for none).
     */
    double rimHeight(double height, double water, double e, double x, double z) {
        double lifted = Math.max(height, Math.max(AtlasCore.SEA_LEVEL + 2, rimY + 3));
        if (water > height) lifted = Math.max(lifted, water + 2);
        if (e >= falloff) {
            return height + (lifted - height) * smoothstep(falloff + LIP, falloff, e);
        }
        double t = clamp(1 - e / falloff, 0, 1);
        double round = 1 - Math.sqrt(Math.max(0, 1 - t * t)); // a quarter circle: level, then down to the rim
        double rough = 2.5 * GradientNoise.noise2(noise ^ 0x31L, x / 11.0, z / 11.0) * (1 - round);
        return lifted + (rimY + 1 - lifted) * round + rough;
    }

    /** For the river network: the lip and falloff as a wall, so rivers keep away from the edge. */
    double rimWall(double height, double e) {
        if (e < 0) return 600;
        return height + 140 * smoothstep(falloff + LIP + 32, 0, e);
    }

    /** The island's thickness under the rim height, {@code e} blocks inside the rim. */
    public double thickness(double e, double x, double z) {
        double bowl = depth * Math.pow(clamp(e / width, 0, 1), 0.65);
        double lumps = 14 * (0.5 + 0.5 * GradientNoise.noise2(noise ^ 0x41L, x / 70.0, z / 70.0))
                + 30 * Math.max(0, GradientNoise.noise2(noise ^ 0x42L, x / 10.0, z / 10.0) - 0.3)
                + 8 * Math.max(0, GradientNoise.noise2(noise ^ 0x43L, x / 4.0, z / 4.0) - 0.4);
        return 4 + bowl + lumps * smoothstep(0, 48, e);
    }

    /** The underside's height at (x, z): air below it. Far under the world's floor where it doesn't reach. */
    public double underside(double x, double z) {
        if (!bounded) return -1e9;
        double e = edge(x, z);
        if (e < 0) return 1e9;
        return rimY - thickness(e, x, z);
    }

    /**
     * True if a footprint ({@code reach} round (x, z), going down to {@code minY}) lies wholly on the
     * floor, clear of its edge, its underside and its pads. Always true in an ordinary world. For set
     * pieces, caverns, sky isles and structures deciding whether they may stand.
     */
    public boolean holds(double x, double z, double reach, double minY) {
        if (!active) return true;
        for (int k = 0; k < 9; k++) {
            double a = k * Math.PI / 4, d = k == 8 ? 0 : reach;
            double px = x + Math.cos(a) * d, pz = z + Math.sin(a) * d;
            if (bounded) {
                double e = edge(px, pz);
                if (e < falloff + LIP + 16) return false;
                if (rimY - thickness(e, px, pz) + SHELL + 8 > minY) return false;
            }
        }
        return clearOfPads(x - reach, z - reach, x + reach, z + reach, 0);
    }

    /**
     * True if a structure's box may stand: on the floor (its corners and middle in from the rim, over
     * the underside) and off every pad. Always true in an ordinary world.
     */
    public boolean holdsBox(int minX, int minY, int minZ, int maxX, int maxZ) {
        if (!active) return true;
        if (bounded) {
            for (int k = 0; k < 5; k++) {
                double px = k == 4 ? (minX + maxX) / 2.0 : (k & 1) == 0 ? minX : maxX;
                double pz = k == 4 ? (minZ + maxZ) / 2.0 : (k & 2) == 0 ? minZ : maxZ;
                double e = edge(px, pz);
                if (e < falloff / 2) return false;
                if (rimY - thickness(e, px, pz) + 4 > minY) return false;
            }
        }
        return clearOfPads(minX, minZ, maxX, maxZ, 2);
    }

    /** True if a box keeps clear of every pad and its blend band, by {@code margin} more. */
    public boolean clearOfPads(double minX, double minZ, double maxX, double maxZ, double margin) {
        for (FloorSpec.Pad p : pads) {
            double r = p.radius() + p.blend() + margin;
            double nx = clamp(p.x(), minX, maxX), nz = clamp(p.z(), minZ, maxZ);
            if (Math.hypot(p.x() - nx, p.z() - nz) < r) return false;
        }
        return true;
    }

    // ---- pads

    public List<FloorSpec.Pad> pads() {
        return pads;
    }

    /** A pad's level (resolved once the core is built). */
    public double padLevel(int i) {
        double[] y = padY;
        return y == null ? Double.NaN : y[i];
    }

    boolean padsReady() {
        return padY != null;
    }

    /** Gives each pad without a level the natural ground there: the land before rivers, averaged over the pad. */
    void resolvePads(DoubleBinaryOperator ground) {
        double[] y = new double[pads.size()];
        for (int i = 0; i < y.length; i++) {
            FloorSpec.Pad p = pads.get(i);
            if (!Double.isNaN(p.y())) {
                y[i] = Math.floor(p.y()) + 0.5;
                continue;
            }
            double sum = ground.applyAsDouble(p.x(), p.z());
            for (int k = 0; k < 8; k++) {
                double a = k * Math.PI / 4;
                sum += ground.applyAsDouble(p.x() + Math.cos(a) * p.radius() * 0.7, p.z() + Math.sin(a) * p.radius() * 0.7);
            }
            // Half a block over a whole level: the ground's top block is then exactly that level.
            y[i] = Math.floor(Math.max(sum / 9, AtlasCore.SEA_LEVEL + 2)) + 0.5;
        }
        padY = y;
    }
}
