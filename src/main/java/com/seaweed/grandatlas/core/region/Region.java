package com.seaweed.grandatlas.core.region;

import com.seaweed.grandatlas.core.noise.GradientNoise;

/**
 * One region in a map: a type, its place in the tree, and its footprint, a rotated ellipse with a
 * wobbled edge (never a drawn oval).
 *
 * @param index    its number in the map (parents always come before their children)
 * @param def      its type
 * @param parent   its parent's index, or -1 at the top level
 * @param depth    0 at the top level
 * @param x        the footprint's centre
 * @param z        the footprint's centre
 * @param a        half the footprint's length
 * @param b        half its width
 * @param angle    the length's direction, radians
 * @param seed     its own seed: the wobble, its sockets, and a stable seed for names (see {@link #nameSeed})
 * @param closest  true if no spot fitted its land and the closest fit was used instead
 */
public record Region(int index, RegionDef def, int parent, int depth, double x, double z, double a, double b,
                     double angle, long seed, boolean closest) {

    /** How far out the edge's wobble may push the footprint, as a share of the axes. */
    static final double WOBBLE = 0.1;

    /** The radius of a circle holding the whole footprint. */
    public double reach() {
        return a * (1 + WOBBLE);
    }

    /**
     * Where (x, z) lies in the footprint: under 1 inside, 1 on the edge, more outside. The edge
     * wobbles with the angle (sampled on a circle, so there is no seam).
     */
    public double inside(double px, double pz) {
        double dx = px - x, dz = pz - z, c = Math.cos(angle), s = Math.sin(angle);
        double u = (dx * c + dz * s) / a, v = (-dx * s + dz * c) / b;
        double r = Math.sqrt(u * u + v * v);
        if (r < 1e-9) return 0;
        double wob = 1 + WOBBLE * GradientNoise.noise2(seed, 1.7 * u / r, 1.7 * v / r);
        return r / wob;
    }

    public boolean contains(double px, double pz) {
        return inside(px, pz) <= 1;
    }

    /** A seed for names and anything else that must stay the same for this region on every machine. */
    public long nameSeed() {
        return GradientNoise.mix(seed ^ 0x4E414D45L);
    }
}
