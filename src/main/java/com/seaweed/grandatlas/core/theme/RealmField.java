package com.seaweed.grandatlas.core.theme;

import com.seaweed.grandatlas.core.noise.GradientNoise;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where a world's realms lie and how each one's floor plan landed (docs/THEMES.md, T2). The world is cut
 * into {@link RealmSpec#cell}-block squares; each may hold one realm, centred in its middle (so neighbouring
 * realms never touch). A realm is placed whole or not at all: its ground must be mostly land, and every
 * required part must find a spot on land clear of the others. Fixed parts keep their compass place (a
 * nudge at most); wandering ones try a few spots within their range. Every square depends only on the seed,
 * the spec and the world's own land and climate, so realms come out the same in any order. Thread-safe.
 */
public final class RealmField {
    /** One part as it landed. */
    public record Placed(RealmDef.Part def, int copy, double x, double z, double r, long seed) {
        /**
         * 0 at the centre, 1 on its rim, more outside. The rim is warped and wobbles with the direction, as
         * a macro's footprint does, so a part reads as country, not a circle.
         */
        public double edge(double px, double pz) {
            double raw = Math.hypot(px - x, pz - z);
            if (raw > r * 2.3) return raw / r; // past the most the warp and wobble can reach
            double wx = px + 0.3 * r * com.seaweed.grandatlas.core.noise.Fractal.fbm(seed, px / (r * 0.9), pz / (r * 0.9), 2);
            double wz = pz + 0.3 * r * com.seaweed.grandatlas.core.noise.Fractal.fbm(seed ^ 0x5A5AL, px / (r * 0.9), pz / (r * 0.9), 2);
            double dx = wx - x, dz = wz - z, d = Math.sqrt(dx * dx + dz * dz);
            if (d > r * 2.2) return d / r;
            double ux = d > 1e-6 ? dx / d : 1, uz = d > 1e-6 ? dz / d : 0;
            double wob = 1 + 0.22 * GradientNoise.noise2(seed ^ 0x3C3CL, ux * 1.6, uz * 1.6)
                    + 0.08 * GradientNoise.noise2(seed ^ 0x77L, ux * 4.1, uz * 4.1);
            return d / (r * wob);
        }

        /** The part's pull at a spot: 1 over its middle, easing to 0 at 1.4 of its rim. */
        public double weight(double px, double pz) {
            double d = edge(px, pz);
            if (d >= 1.4) return 0;
            if (d <= 0.6) return 1;
            double t = (1.4 - d) / 0.8;
            return t * t * (3 - 2 * t);
        }
    }

    /** One realm in the world. */
    public record Realm(RealmDef def, int i, int j, double x, double z, double radius, double turn,
                        double p1, double p2, double p3, List<Placed> parts, long seed) {
        /** 0 at the centre, 1 on the (wobbling) rim, more outside. */
        public double edge(double px, double pz) {
            double dx = px - x, dz = pz - z, r = Math.hypot(dx, dz) / radius;
            if (r > 1.4) return r;
            double th = Math.atan2(dz, dx);
            return r / (1 + 0.08 * Math.sin(3 * th + p1) + 0.05 * Math.sin(5 * th + p2) + 0.03 * Math.sin(8 * th + p3));
        }

        /** The realm's pull: 1 over its middle 70%, easing to 0 at the rim. */
        public double weight(double px, double pz) {
            double e = edge(px, pz);
            if (e >= 1) return 0;
            if (e <= INNER) return 1;
            double t = (1 - e) / (1 - INNER);
            return t * t * (3 - 2 * t);
        }

        public long id() {
            return ((long) i << 32) ^ (j & 0xFFFFFFFFL);
        }

        /** The first placed copy of a part, or null. */
        public Placed part(String id) {
            for (Placed p : parts) if (p.def().id().equals(id)) return p;
            return null;
        }

        public double reach() {
            return radius * 1.17;
        }
    }

    /** A realm's pull at a spot, and its part pulling hardest there (null on open ground). */
    public record Hit(Realm realm, double weight, Placed part, double partWeight) {}

    static final double INNER = 0.7;
    /** Continentalness that counts as land for a realm (the coast included: the sea starts at -0.06). */
    private static final double LAND = -0.03;
    /** How much more often a square tries a flagship than the share asks for (tuned with realmProbe). */
    private static final double FLAGSHIP_TRY = 3;
    private static final int TRIES = 8, PART_TRIES = 10;
    private static final Realm NOTHING = new Realm(null, 0, 0, 0, 0, 1, 0, 0, 0, 0, List.of(), 0);

    private final RealmSpec spec;
    private final long salt;
    private final ThemeField.Climate climate;
    private final ConcurrentHashMap<Long, Realm> cells = new ConcurrentHashMap<>();

    public RealmField(long seed, RealmSpec spec, ThemeField.Climate climate) {
        this.spec = spec;
        this.salt = GradientNoise.mix(seed ^ 0x5EA1D0C7L);
        this.climate = climate;
    }

    public RealmSpec spec() {
        return spec;
    }

    public boolean isEmpty() {
        return spec.isEmpty();
    }

    /** The realm of square (i, j), or null. */
    public Realm cell(int i, int j) {
        if (spec.isEmpty()) return null;
        long key = ((long) i << 32) ^ (j & 0xFFFFFFFFL);
        Realm r = cells.get(key);
        if (r == null) {
            if (cells.size() > 16384) cells.clear();
            r = build(i, j);
            cells.putIfAbsent(key, r);
        }
        return r == NOTHING ? null : r;
    }

    /** The realm whose ground (its reach plus {@code margin}) takes in (x, z), or null: realms never overlap. */
    public Realm near(double x, double z, double margin) {
        if (spec.isEmpty()) return null;
        double cell = spec.cell();
        int ci = (int) Math.floor(x / cell), cj = (int) Math.floor(z / cell);
        int span = margin > cell * 0.3 ? 2 : 1;
        for (int dj = -span; dj <= span; dj++) {
            for (int di = -span; di <= span; di++) {
                Realm r = cell(ci + di, cj + dj);
                if (r != null && Math.hypot(x - r.x(), z - r.z()) < r.reach() * 1.3 + margin) return r;
            }
        }
        return null;
    }

    /** The realm over (x, z) with its pull and its strongest part, or null outside every realm. */
    public Hit at(double x, double z) {
        if (spec.isEmpty()) return null;
        double cell = spec.cell();
        int ci = (int) Math.floor(x / cell), cj = (int) Math.floor(z / cell);
        for (int dj = -1; dj <= 1; dj++) {
            for (int di = -1; di <= 1; di++) {
                Realm r = cell(ci + di, cj + dj);
                if (r == null) continue;
                double w = r.weight(x, z);
                Placed best = null;
                double bw = 0;
                for (Placed p : r.parts()) {
                    double pw = p.weight(x, z);
                    if (pw > bw) {
                        bw = pw;
                        best = p;
                    }
                }
                if (w > 0 || bw > 0) return new Hit(r, w, best, bw);
            }
        }
        return null;
    }

    /**
     * The climate at (x, z) with a realm's pull: its open ground's first, then each part's by its own weight,
     * weakest first, so where parts meet the climate stays smooth.
     */
    public void steer(double x, double z, double[] tw) {
        if (spec.isEmpty()) return;
        double cell = spec.cell();
        int ci = (int) Math.floor(x / cell), cj = (int) Math.floor(z / cell);
        for (int dj = -1; dj <= 1; dj++) {
            for (int di = -1; di <= 1; di++) {
                Realm r = cell(ci + di, cj + dj);
                if (r == null || r.edge(x, z) > 1.5) continue;
                double w = r.weight(x, z);
                if (w > 0) pull(r.def().steerT(), r.def().steerW(), w * r.def().strength(), tw);
                // Parts weakest first: at most a few overlap, so a small insertion order is enough.
                Placed a = null, b = null, c = null;
                double wa = 0, wb = 0, wc = 0;
                for (Placed p : r.parts()) {
                    double pw = p.weight(x, z);
                    if (pw <= 0) continue;
                    if (pw > wa) {
                        c = b; wc = wb; b = a; wb = wa; a = p; wa = pw;
                    } else if (pw > wb) {
                        c = b; wc = wb; b = p; wb = pw;
                    } else if (pw > wc) {
                        c = p; wc = pw;
                    }
                }
                if (c != null) pull(c.def().steerT(), c.def().steerW(), wc * c.def().strength(), tw);
                if (b != null) pull(b.def().steerT(), b.def().steerW(), wb * b.def().strength(), tw);
                if (a != null) pull(a.def().steerT(), a.def().steerW(), wa * a.def().strength(), tw);
                return;
            }
        }
    }

    private static void pull(double t, double w, double k, double[] tw) {
        if (k <= 0) return;
        if (!Double.isNaN(t)) tw[0] += (t - tw[0]) * k;
        if (!Double.isNaN(w)) tw[1] += (w - tw[1]) * k;
    }

    private Realm build(int i, int j) {
        long h = GradientNoise.hash(salt, i, j);
        if (unit(h, 1) >= spec.chance()) return NOTHING;
        // The square's pick first; a flagship that can't find room gives way to a standard realm.
        Boolean flag = null;
        for (int round = 0; round < 2; round++) {
            RealmDef def = pick(h, round, flag);
            if (def == null) return NOTHING;
            Realm r = place(def, i, j, GradientNoise.mix(h ^ (0xB0A7L * (round + 1))));
            if (r != null) return r;
            if (!def.flagship()) return NOTHING;
            flag = false;
        }
        return NOTHING;
    }

    private Realm place(RealmDef def, int i, int j, long h) {
        double radius = lerp(unit(h, 5), def.minSize(), def.maxSize()) / 2;
        double cell = spec.cell();
        double min = def.minSize() / 2;
        for (int tryNo = 0; tryNo < TRIES; tryNo++) {
            if (tryNo == TRIES / 2) radius = min; // half the tries at its drawn size, half at its smallest
            double x = (i + 0.36 + 0.28 * unit(h, 20 + 2 * tryNo)) * cell;
            double z = (j + 0.36 + 0.28 * unit(h, 21 + 2 * tryNo)) * cell;
            if (!roomy(x, z, radius)) continue;
            double turn = def.rotate() ? unit(h, 60 + tryNo) * Math.PI * 2 : 0;
            List<Placed> parts = layout(def, x, z, radius, turn, GradientNoise.mix(h ^ (0xF1A7L + tryNo)));
            if (parts == null) continue;
            return new Realm(def, i, j, x, z, radius, turn, unit(h, 8) * 6.283, unit(h, 9) * 6.283, unit(h, 10) * 6.283,
                    List.copyOf(parts), GradientNoise.mix(h ^ 0x9EA1L));
        }
        return null;
    }

    /** Flagship or not first (by the spec's share, when both kinds exist), then by weight within the kind. */
    private RealmDef pick(long h, int round, Boolean force) {
        boolean anyFlag = false, anyStd = false;
        for (RealmDef d : spec.realms()) {
            if (d.weight() <= 0) continue;
            if (d.flagship()) anyFlag = true;
            else anyStd = true;
        }
        if (!anyFlag && !anyStd) return null;
        // Flagships need far more room, so most squares can't take one: a square tries one first this many
        // times as often as the share asked for, so that about that share of the realms placed are flagships.
        boolean flag = force != null ? force && anyFlag : anyFlag && (!anyStd || unit(h, 2) < Math.min(1, spec.flagshipShare() * FLAGSHIP_TRY));
        if (force != null && !force && !anyStd) return null;
        double total = 0;
        for (RealmDef d : spec.realms()) if (d.flagship() == flag && d.weight() > 0) total += d.weight();
        double pick = unit(h, 3 + round) * total;
        RealmDef last = null;
        for (RealmDef d : spec.realms()) {
            if (d.flagship() != flag || d.weight() <= 0) continue;
            last = d;
            pick -= d.weight();
            if (pick <= 0) return d;
        }
        return last;
    }

    /** Mostly land: its heart, and three quarters of its ground (a coast along one side is fine). */
    private boolean roomy(double x, double z, double radius) {
        if (climate.at(x, z)[0] < 0.1) return false;
        int land = 0, n = 0;
        for (double f : new double[] {0.3, 0.6, 0.88}) {
            int ring = f < 0.5 ? 8 : f < 0.8 ? 14 : 20;
            for (int k = 0; k < ring; k++) {
                double a = (k + f) * Math.PI * 2 / ring;
                n++;
                if (climate.at(x + Math.cos(a) * radius * f, z + Math.sin(a) * radius * f)[0] >= LAND) land++;
            }
        }
        return land >= n * 0.72;
    }

    /** Lays out every part, fixed ones first; null if a required part finds no spot. */
    private List<Placed> layout(RealmDef def, double cx, double cz, double radius, double turn, long h) {
        List<Placed> out = new ArrayList<>();
        int k = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (RealmDef.Part p : def.parts()) {
                if (p.fixed() != (pass == 0)) continue;
                for (int copy = 0; copy < p.count(); copy++) {
                    long ph = GradientNoise.mix(h + (++k) * 0x9E3779B97F4A7C15L);
                    Placed got = null;
                    for (int t = 0; t < PART_TRIES && got == null; t++) {
                        double bearing, dist;
                        if (Double.isNaN(p.angle()) || copy > 0) { // anywhere in its band
                            bearing = unit(ph, 3 * t) * Math.PI * 2;
                            dist = Double.isNaN(p.angle()) ? lerp(unit(ph, 3 * t + 1), 0.2, 0.85) : p.dist() * (0.85 + 0.3 * unit(ph, 3 * t + 1));
                        } else {
                            // A fixed part: exactly where the plan says, then only a nudge. A wandering one roams its range.
                            double roam = p.fixed() ? (t == 0 ? 0 : 0.05) : p.wander();
                            bearing = Math.toRadians(p.angle()) + (unit(ph, 3 * t) - 0.5) * 2 * roam * 0.44;
                            dist = p.dist() * (1 + (unit(ph, 3 * t + 1) - 0.5) * 2 * roam * 0.15);
                        }
                        bearing += turn;
                        double r = p.size() * radius;
                        double x = cx + Math.sin(bearing) * dist * radius, z = cz - Math.cos(bearing) * dist * radius;
                        if (fits(x, z, r, out)) got = new Placed(p, copy, x, z, r, GradientNoise.mix(ph ^ 0xED6EL));
                    }
                    if (got != null) out.add(got);
                    else if (p.required()) return null;
                }
            }
        }
        return out;
    }

    /** On land (its heart and most of a ring round it) and clear of the parts already down. */
    private boolean fits(double x, double z, double r, List<Placed> placed) {
        for (Placed q : placed) if (Math.hypot(q.x() - x, q.z() - z) < (q.r() + r) * 0.9) return false;
        if (climate.at(x, z)[0] < 0.05) return false;
        int land = 0;
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4;
            if (climate.at(x + Math.cos(a) * r * 0.75, z + Math.sin(a) * r * 0.75)[0] >= LAND) land++;
        }
        return land >= 6;
    }

    private static double unit(long h, int k) {
        return (GradientNoise.mix(h + k * 0x9E3779B97F4A7C15L) >>> 11) * 0x1.0p-53;
    }

    private static double lerp(double t, double a, double b) {
        return a + (b - a) * t;
    }
}
