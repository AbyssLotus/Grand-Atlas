package com.seaweed.grandatlas.core.theme;

import com.seaweed.grandatlas.core.noise.GradientNoise;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where a world's themes lie (docs/THEMES.md). The world is cut into {@link ThemeSpec#cell}-block
 * squares; each may hold one theme, centred somewhere in its middle half, picked among the themes whose
 * climate band holds the world's own climate there (on land only), with the spec's chance. A theme is a
 * rotated ellipse with a wobbling rim; its pull is full over its middle and fades to nothing at the rim.
 * Every square depends only on the seed, the spec and the world's own climate at its centre, so themes
 * come out the same in any order, on any thread. Thread-safe.
 */
public final class ThemeField {
    /** The world's own continentalness, temperature and humidity at a spot, before any theme. */
    public interface Climate {
        /** {continentalness, temperature, humidity} */
        double[] at(double x, double z);
    }

    /**
     * One theme in the world: its square (i, j), centre, half-axes, angle and the seed its details draw from.
     */
    public record Theme(ThemeDef def, int i, int j, double x, double z, double a, double b, double angle,
                        double p1, double p2, double p3, long seed) {
        /** 0 at the centre, 1 on the (wobbling) rim, more outside. */
        public double edge(double px, double pz) {
            double dx = px - x, dz = pz - z;
            double c = Math.cos(angle), s = Math.sin(angle);
            double u = (dx * c + dz * s) / a, v = (-dx * s + dz * c) / b;
            double r = Math.sqrt(u * u + v * v);
            if (r > 1.6) return r;
            double th = Math.atan2(v, u);
            double wob = 1 + 0.14 * Math.sin(3 * th + p1) + 0.08 * Math.sin(5 * th + p2) + 0.05 * Math.sin(8 * th + p3);
            return r / wob;
        }

        /** The theme's pull at a spot: 1 over its middle, easing to 0 at the rim. */
        public double weight(double px, double pz) {
            double e = edge(px, pz);
            if (e >= 1) return 0;
            if (e <= INNER) return 1;
            double t = (1 - e) / (1 - INNER);
            return t * t * (3 - 2 * t);
        }

        /** Its world-wide id: the square it sits in. */
        public long id() {
            return ((long) i << 32) ^ (j & 0xFFFFFFFFL);
        }

        public double reach() {
            return a * 1.3;
        }
    }

    /** A theme's pull at a spot. */
    public record Hit(Theme theme, double weight) {}

    /** Where the pull is full: the middle 55% of the radius. */
    static final double INNER = 0.55;
    /** Spots a square tries for its theme's heart. */
    static final int TRIES = 4;
    private static final Theme NOTHING = new Theme(null, 0, 0, 0, 0, 1, 1, 0, 0, 0, 0, 0);

    private final ThemeSpec spec;
    private final long salt;
    private final Climate climate;
    private final ConcurrentHashMap<Long, Theme> cells = new ConcurrentHashMap<>();
    /** The world's realms (T2), or null for none. */
    private final RealmField realms;
    private final java.util.Map<String, ThemeDef> byId = new java.util.HashMap<>();

    public ThemeField(long seed, ThemeSpec spec, Climate climate) {
        this.spec = spec;
        this.salt = GradientNoise.mix(seed ^ 0x7E3E5F1E1DL);
        this.climate = climate;
        this.realms = spec.realms().isEmpty() ? null : new RealmField(seed, spec.realms(), climate);
        for (ThemeDef d : spec.themes()) byId.put(d.id(), d);
    }

    /** The world's realms (T2), or null if it has none. */
    public RealmField realms() {
        return realms;
    }

    public ThemeSpec spec() {
        return spec;
    }

    public boolean isEmpty() {
        return spec.isEmpty();
    }

    /** The theme of square (i, j), or null if it has none. */
    public Theme cell(int i, int j) {
        if (spec.noThemes()) return null;
        long key = ((long) i << 32) ^ (j & 0xFFFFFFFFL);
        Theme t = cells.get(key);
        if (t == null) {
            if (cells.size() > 65536) cells.clear();
            t = build(i, j);
            cells.putIfAbsent(key, t);
        }
        return t == NOTHING ? null : t;
    }

    private Theme build(int i, int j) {
        long h = GradientNoise.hash(salt, i, j);
        if (unit(h, 1) >= spec.chance()) return NOTHING;
        double cell = spec.cell();
        // Up to four spots in the square's middle half, first that suits a theme: its heart on land (it may
        // run out over the sea) and its climate in some theme's band.
        double x = 0, z = 0, total = 0;
        double[] fits = new double[spec.themes().size()];
        for (int tryNo = 0; tryNo < TRIES && total <= 0; tryNo++) {
            x = (i + 0.25 + 0.5 * unit(h, 20 + 2 * tryNo)) * cell;
            z = (j + 0.25 + 0.5 * unit(h, 21 + 2 * tryNo)) * cell;
            double[] c = climate.at(x, z);
            if (c[0] < 0.08) continue;
            total = 0;
            for (int k = 0; k < fits.length; k++) total += fits[k] = spec.themes().get(k).fit(c[1], c[2]);
        }
        if (total <= 0) return NOTHING;
        // A realm's ground is its own: no theme has its heart there (one may still fade in over a realm's rim).
        if (realms != null) {
            RealmField.Hit rh = realms.at(x, z);
            if (rh != null && rh.realm().edge(x, z) < 1.15) return NOTHING;
        }
        double pick = unit(h, 4) * total;
        ThemeDef def = spec.themes().get(fits.length - 1);
        for (int k = 0; k < fits.length; k++) {
            pick -= fits[k];
            if (pick <= 0 && fits[k] > 0) {
                def = spec.themes().get(k);
                break;
            }
        }
        double length = lerp(unit(h, 5), def.minSize(), def.maxSize());
        // Never wider than the square leaves room for, so a theme only ever reaches its own and the next squares.
        length = Math.min(length, cell * 1.1);
        double a = length / 2, b = Math.max(64, a * lerp(unit(h, 6), def.minAspect(), def.maxAspect()));
        return new Theme(def, i, j, x, z, a, b, unit(h, 7) * Math.PI, unit(h, 8) * 6.283, unit(h, 9) * 6.283, unit(h, 10) * 6.283,
                GradientNoise.mix(h ^ 0x51DEL));
    }

    /**
     * The theme pulling hardest at (x, z), or null where none does. Over a realm (T2) this is the theme whose
     * small places the realm's part there asks for (igloos in its snow), else the realm itself as a theme.
     */
    public Hit at(double x, double z) {
        Hit th = themeAt(x, z);
        if (realms == null) return th;
        RealmField.Hit rh = realms.at(x, z);
        if (rh == null) return th;
        double w = rh.weight();
        ThemeDef def = null;
        double cx = rh.realm().x(), cz = rh.realm().z(), r = rh.realm().radius();
        if (rh.part() != null && !rh.part().def().places().isEmpty() && rh.partWeight() >= 0.3) {
            def = byId.get(rh.part().def().places());
            w = Math.max(w, rh.partWeight());
            cx = rh.part().x();
            cz = rh.part().z();
            r = rh.part().r();
        }
        if (def == null) def = rh.realm().def().places().isEmpty() ? null : byId.get(rh.realm().def().places());
        if (def == null) def = rh.realm().def().asTheme();
        if (w <= 0 || th != null && th.weight() > w) return th;
        return new Hit(new Theme(def, rh.realm().i(), rh.realm().j(), cx, cz, r, r, 0, 0, 0, 0, rh.realm().seed()), w);
    }

    /** The T1 theme pulling hardest at (x, z), realms aside. */
    public Hit themeAt(double x, double z) {
        if (spec.noThemes()) return null;
        double cell = spec.cell();
        int ci = (int) Math.floor(x / cell), cj = (int) Math.floor(z / cell);
        Theme best = null;
        double bestW = 0;
        for (int dj = -1; dj <= 1; dj++) {
            for (int di = -1; di <= 1; di++) {
                Theme t = cell(ci + di, cj + dj);
                if (t == null) continue;
                double w = t.weight(x, z);
                if (w > bestW) {
                    bestW = w;
                    best = t;
                }
            }
        }
        return best == null ? null : new Hit(best, bestW);
    }

    /**
     * The climate at (x, z) with the themes' pull: {temperature, humidity}. Where themes meet, each draws
     * by its own weight in turn (strongest last), so the climate stays smooth across both rims.
     */
    public void steer(double x, double z, double[] tw) {
        if (spec.isEmpty()) return;
        // Over a realm the themes give way: their pull fades as the realm's grows, then the realm draws.
        double keep = 1;
        RealmField.Hit rh = realms == null ? null : realms.at(x, z);
        if (rh != null) keep = 1 - rh.weight();
        if (keep > 0 && !spec.noThemes()) steerThemes(x, z, tw, keep);
        if (rh != null) realms.steer(x, z, tw);
    }

    private void steerThemes(double x, double z, double[] tw, double keep) {
        double cell = spec.cell();
        int ci = (int) Math.floor(x / cell), cj = (int) Math.floor(z / cell);
        Theme first = null, second = null;
        double w1 = 0, w2 = 0;
        for (int dj = -1; dj <= 1; dj++) {
            for (int di = -1; di <= 1; di++) {
                Theme t = cell(ci + di, cj + dj);
                if (t == null) continue;
                double w = t.weight(x, z);
                if (w <= 0) continue;
                if (w > w1) {
                    second = first;
                    w2 = w1;
                    first = t;
                    w1 = w;
                } else if (w > w2) {
                    second = t;
                    w2 = w;
                }
            }
        }
        if (second != null) pull(second.def(), w2 * keep, tw);
        if (first != null) pull(first.def(), w1 * keep, tw);
    }

    private static void pull(ThemeDef d, double w, double[] tw) {
        double k = w * d.strength();
        if (!Double.isNaN(d.steerT())) tw[0] += (d.steerT() - tw[0]) * k;
        if (!Double.isNaN(d.steerW())) tw[1] += (d.steerW() - tw[1]) * k;
    }

    private static double unit(long h, int k) {
        return (GradientNoise.mix(h + k * 0x9E3779B97F4A7C15L) >>> 11) * 0x1.0p-53;
    }

    private static double lerp(double t, double a, double b) {
        return a + (b - a) * t;
    }
}
