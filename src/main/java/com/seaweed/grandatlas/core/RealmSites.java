package com.seaweed.grandatlas.core;

import static com.seaweed.grandatlas.core.Maths.smoothstep;

import com.seaweed.grandatlas.core.noise.GradientNoise;
import com.seaweed.grandatlas.core.theme.RealmDef;
import com.seaweed.grandatlas.core.theme.RealmField;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The T2 realms' landmark sites and sightlines (docs/THEMES.md, phase 3): where each part's landmark will
 * stand, a pad levelled for it, and view lanes between the landmarks and their realm's hub, kept open
 * ("landmarks go on the best high ground and must see each other: small hills in the way are shaved down
 * and big trees kept out of a thin view lane", the T2 review, 2026-12-07).
 *
 * <p>Everything is worked out from the shaped ground (realm shapes on, lanes and pads off), once per realm,
 * and the same in any order. The builds themselves are phase 4: the sites are left empty.
 */
public final class RealmSites {
    /** A landmark's spot: its pad's centre and level, the pad's radius, and the way it faces (radians, 0 = east). */
    public record Site(long realm, String part, int copy, String landmark, double x, double z, int y, double radius,
                       double facing, boolean hub, boolean sight) {}

    /** A view lane between two sites' eyes, and whether it is open (false: a mountain stands in it, left whole). */
    public record Lane(Site a, Site b, double ay, double by, boolean open, double shave) {}

    record Plan(List<Site> sites, List<Lane> lanes) {}

    /** Eyes this far over a pad: a keep's top floor, a temple's steps. */
    static final double EYE = 14;
    /** Ground kept this far under a lane's line, so the view clears trees on what's left. */
    static final double CLEAR = 8;
    /** The most a lane shaves off a hill: more than this and the hill is a mountain, and the view is lost. */
    static final double MAX_SHAVE = 36;
    /** A lane's open core, either side of its line; past it the cut eases back to the land. */
    static final double LANE_HALF = 18;

    private final RealmField realms;
    private final java.util.function.ToDoubleBiFunction<Double, Double> shaped;
    private final java.util.function.BiPredicate<Double, Double> dry;
    private final Map<Long, Plan> plans = new ConcurrentHashMap<>();
    private final ThreadLocal<boolean[]> off = ThreadLocal.withInitial(() -> new boolean[1]);

    /**
     * @param shaped the ground with the realm shapes, before rivers (called with lanes and pads off)
     * @param dry    true where that ground is dry land a pad can stand on (no held water, over the sea)
     */
    RealmSites(RealmField realms, java.util.function.ToDoubleBiFunction<Double, Double> shaped,
               java.util.function.BiPredicate<Double, Double> dry) {
        this.realms = realms;
        this.shaped = shaped;
        this.dry = dry;
    }

    /** True while the sites are being worked out on this thread: lanes and pads stay off. */
    boolean measuring() {
        return off.get()[0];
    }

    /** The realm's landmark sites, worked out once. */
    public List<Site> sites(RealmField.Realm r) {
        return plan(r).sites();
    }

    public List<Lane> lanes(RealmField.Realm r) {
        return plan(r).lanes();
    }

    private Plan plan(RealmField.Realm r) {
        Plan p = plans.get(r.id());
        if (p != null) return p;
        boolean[] m = off.get();
        boolean was = m[0];
        m[0] = true;
        try {
            p = build(r);
        } finally {
            m[0] = was;
        }
        Plan prev = plans.putIfAbsent(r.id(), p);
        return prev != null ? prev : p;
    }

    private double ground(double x, double z) {
        return shaped.applyAsDouble(x, z);
    }

    private Plan build(RealmField.Realm r) {
        // The hub first: the marked one, else the landmark nearest the realm's centre.
        RealmField.Placed hubPart = null;
        double best = Double.MAX_VALUE;
        for (RealmField.Placed p : r.parts()) {
            RealmDef.Landmark l = p.def().landmark();
            if (l == null) continue;
            double d = (l.hub() ? -1e9 : 0) + Math.hypot(p.x() - r.x(), p.z() - r.z());
            if (d < best) {
                best = d;
                hubPart = p;
            }
        }
        List<Site> sites = new ArrayList<>();
        if (hubPart == null) return new Plan(List.of(), List.of());
        Site hub = site(r, hubPart, null);
        if (hub != null) sites.add(hub);
        for (RealmField.Placed p : r.parts()) {
            if (p == hubPart || p.def().landmark() == null) continue;
            Site s = site(r, p, hub);
            if (s != null) sites.add(s);
        }
        List<Lane> lanes = new ArrayList<>();
        if (hub != null) {
            for (Site s : sites) {
                if (s == hub || !s.sight()) continue;
                lanes.add(lane(hub, s));
            }
        }
        return new Plan(List.copyOf(sites), List.copyOf(lanes));
    }

    /** A part's landmark site, or null if none of its spots is dry ground. */
    private Site site(RealmField.Realm r, RealmField.Placed p, Site hub) {
        RealmDef.Landmark l = p.def().landmark();
        double pr = p.r(), rad = l.radius();
        double hx = hub != null ? hub.x() : r.x(), hz = hub != null ? hub.z() : r.z();
        double toHub = Math.atan2(hz - p.z(), hx - p.x());
        double bx = Double.NaN, bz = Double.NaN, bestScore = -1e18;
        // Candidates on a sunflower spiral over the part (its middle for heart and low, out to its edge for high).
        int n = l.siting().equals("heart") ? 13 : 40;
        double reach = switch (l.siting()) {
            case "heart" -> Math.min(0.25 * pr, 60);
            case "low" -> 0.5 * pr;
            case "front" -> 0.85 * pr;
            default -> 0.75 * pr;
        };
        for (int k = 0; k < n; k++) {
            double t = (k + 0.5) / n, a = k * 2.39996323 + unit(p.seed(), 7);
            double rr = k == 0 ? 0 : reach * Math.sqrt(t);
            double x = p.x() + Math.cos(a) * rr, z = p.z() + Math.sin(a) * rr;
            if (l.siting().equals("front")) {
                // On the side facing the hub, out from the part's middle (the bridge before the split peaks).
                double side = Math.cos(Math.atan2(z - p.z(), x - p.x()) - toHub);
                if (k > 0 && side < 0.5) continue;
            }
            if (!dry.test(x, z) || !dry.test(x + rad, z) || !dry.test(x - rad, z) || !dry.test(x, z + rad) || !dry.test(x, z - rad)) continue;
            double h = ground(x, z);
            double ring = 0, spread = 0;
            double[] foot = new double[8];
            for (int q = 0; q < 8; q++) {
                double qa = q * Math.PI / 4;
                foot[q] = ground(x + Math.cos(qa) * rad, z + Math.sin(qa) * rad);
                ring += ground(x + Math.cos(qa) * (rad + 60), z + Math.sin(qa) * (rad + 60));
            }
            ring /= 8;
            double lo = h, hi = h;
            for (double f : foot) {
                lo = Math.min(lo, f);
                hi = Math.max(hi, f);
            }
            spread = hi - lo;
            double centre = rr / Math.max(1, pr);
            double score = switch (l.siting()) {
                case "heart" -> -centre * 40 - spread;
                // Calm ground, not the valley floor a river will take (low sites in valleys were flooded).
                case "low" -> -3 * spread - 25 * centre + 2 * Math.min(0, h - ring + 6);
                case "front" -> -3 * spread - 10 * Math.abs(centre - 0.6) + 0.15 * (h - ring);
                default -> (h - ring) + 0.25 * h - 1.5 * spread; // high: proud of the land round it
            };
            // A spot the hub can see counts above all (the temple on the plateau's edge that looks to the castle).
            if (hub != null && l.sight()) score += 70 * seen(x, z, h, hub);
            if (score > bestScore) {
                bestScore = score;
                bx = x;
                bz = z;
            }
        }
        if (Double.isNaN(bx)) return null;
        // The pad's level: the middle of its footprint, so as much is cut as filled.
        double[] hs = new double[9];
        hs[0] = ground(bx, bz);
        for (int q = 0; q < 8; q++) hs[q + 1] = ground(bx + Math.cos(q * Math.PI / 4) * rad * 0.7, bz + Math.sin(q * Math.PI / 4) * rad * 0.7);
        java.util.Arrays.sort(hs);
        int y = (int) Math.round(hs[4]);
        double facing = hub == null ? Math.atan2(r.z() - bz, r.x() - bx) : Math.atan2(hz - bz, hx - bx);
        if (hub == null && Math.hypot(r.x() - bx, r.z() - bz) < 1) facing = Math.PI / 2; // at the very centre: face south
        return new Site(r.id(), p.def().id(), p.copy(), l.id(), bx, bz, y, rad, facing, hub == null, l.sight());
    }

    /** 1 if nothing stands over the line from (x, z) to the hub's eye, falling as more stands in the way. */
    private double seen(double x, double z, double h, Site hub) {
        double ay = h + EYE, by = hub.y() + EYE, len = Math.hypot(hub.x() - x, hub.z() - z);
        int steps = (int) Math.max(4, len / 48);
        double worst = 0;
        for (int s = 1; s < steps; s++) {
            double t = (double) s / steps;
            double g = ground(x + (hub.x() - x) * t, z + (hub.z() - z) * t);
            worst = Math.max(worst, g + CLEAR - (ay + (by - ay) * t));
        }
        return 1 - smoothstep(0, MAX_SHAVE * 1.5, worst);
    }

    private Lane lane(Site a, Site b) {
        double ay = a.y() + EYE, by = b.y() + EYE, len = Math.hypot(b.x() - a.x(), b.z() - a.z());
        int steps = (int) Math.max(8, len / 8);
        double worst = 0;
        for (int s = 1; s < steps; s++) {
            double t = (double) s / steps, d = t * len;
            if (d < a.radius() + 24 || len - d < b.radius() + 24) continue; // the pads' own ground
            double g = ground(a.x() + (b.x() - a.x()) * t, a.z() + (b.z() - a.z()) * t);
            worst = Math.max(worst, g + CLEAR - (ay + (by - ay) * t));
        }
        return new Lane(a, b, ay, by, worst <= MAX_SHAVE, Math.max(0, worst));
    }

    /**
     * The ground at (x, z) with the realm's pads levelled and its open lanes cut: a pad eases to its level over
     * 16 blocks past its rim; a lane keeps the ground {@link #CLEAR} under its line in its core, easing back over
     * a width that grows with the cut, so a shaved hill reads as a saddle rather than a slot.
     */
    double apply(RealmField.Realm r, double x, double z, double h) {
        if (off.get()[0]) return h;
        Plan p = plan(r);
        if (p.sites().isEmpty()) return h;
        double out = h;
        for (Lane l : p.lanes()) {
            if (!l.open() || l.shave() <= 0) continue;
            double ax = l.a().x(), az = l.a().z(), vx = l.b().x() - ax, vz = l.b().z() - az;
            double len2 = vx * vx + vz * vz, t = Math.max(0, Math.min(1, ((x - ax) * vx + (z - az) * vz) / len2));
            double d = Math.hypot(x - (ax + t * vx), z - (az + t * vz));
            double ease = 40 + 3 * l.shave();
            if (d > LANE_HALF + ease) continue;
            double line = l.ay() + (l.by() - l.ay()) * t - CLEAR;
            if (out <= line) continue;
            double w = 1 - smoothstep(LANE_HALF, LANE_HALF + ease, d);
            out = out - (out - line) * w;
        }
        for (Site s : p.sites()) {
            double d = Math.hypot(x - s.x(), z - s.z());
            if (d > s.radius() + 16) continue;
            double w = 1 - smoothstep(s.radius(), s.radius() + 16, d);
            out = out + (s.y() - out) * w;
        }
        return out;
    }

    /**
     * The ground a pad holds at (x, z) after the rivers: a valley cut near a pad lowered it (the castle's crown
     * fell 17 blocks to a stream's valley), so dry ground on a pad is raised back toward its level, easing out
     * over 16 blocks. Returns {@code h} where no pad is.
     */
    public double hold(double x, double z, double h) {
        if (off.get()[0]) return h;
        RealmField.Realm r = realms.near(x, z, 0);
        if (r == null) return h;
        double out = h;
        for (Site s : plan(r).sites()) {
            double d = Math.hypot(x - s.x(), z - s.z());
            if (d > s.radius() + 16 || s.y() <= out) continue;
            double w = 1 - smoothstep(s.radius(), s.radius() + 16, d);
            out = Math.max(out, h + (s.y() - h) * w);
        }
        return out;
    }

    /**
     * True if (x, z) (give or take {@code margin}), its ground at {@code groundY}, is in a pad or an open lane's
     * core where the ground comes within 40 blocks of the line: no big tree or rock formation may stand there,
     * or it would hide the landmark.
     */
    public boolean keepClear(double x, double z, double margin, double groundY) {
        RealmField.Realm r = realms.near(x, z, margin);
        if (r == null) return false;
        Plan p = plan(r);
        for (Site s : p.sites()) {
            if (Math.hypot(x - s.x(), z - s.z()) < s.radius() + 6 + margin) return true;
        }
        for (Lane l : p.lanes()) {
            if (!l.open()) continue;
            double ax = l.a().x(), az = l.a().z(), vx = l.b().x() - ax, vz = l.b().z() - az;
            double len2 = vx * vx + vz * vz, t = Math.max(0, Math.min(1, ((x - ax) * vx + (z - az) * vz) / len2));
            if (Math.hypot(x - (ax + t * vx), z - (az + t * vz)) >= LANE_HALF + margin) continue;
            // Only where the ground comes near the line: over a deep valley the view passes high over the
            // trees, and clearing them there cut a bare stripe through the forest.
            if (groundY + 40 > l.ay() + (l.by() - l.ay()) * t) return true;
        }
        return false;
    }

    private static double unit(long seed, int k) {
        return (GradientNoise.hash(seed, k, 5) >>> 11) * 0x1.0p-53;
    }
}
