package com.seaweed.grandatlas.core;

import static com.seaweed.grandatlas.core.Maths.lerp;
import static com.seaweed.grandatlas.core.Maths.smoothstep;

import com.seaweed.grandatlas.core.landform.Landform;
import com.seaweed.grandatlas.core.landform.VolcanicWastes;
import com.seaweed.grandatlas.core.macro.Macro;
import com.seaweed.grandatlas.core.macro.MacroSite;
import com.seaweed.grandatlas.core.macro.MacroField;
import com.seaweed.grandatlas.core.noise.Fractal;
import com.seaweed.grandatlas.core.noise.GradientNoise;
import com.seaweed.grandatlas.core.province.ProvinceMosaic;
import com.seaweed.grandatlas.core.theme.RealmField;
import com.seaweed.grandatlas.core.world.WorldField;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The ground of the T2 realms (docs/THEMES.md): each part's {@code terrain} made real.
 *
 * <ul>
 *   <li>{@code landform:<id>}: every province over the part is that landform (a range in the snow, dunes in
 *       the desert); elsewhere inside a realm only the quiet landforms (lowlands, hills, highlands) may be
 *       picked, so the floor plan isn't lost under whatever the world would have put there.</li>
 *   <li>{@code macro:great_plateau}: a Great Plateau sited on the part, with its summit, lake and river.
 *       No ordinary macro comes near a realm.</li>
 *   <li>{@code landform:volcanic_wastes} also stands one great cone at the part's heart.</li>
 *   <li>{@code shape:<kind>}: a shape laid over the finished ground before rivers are routed, so the
 *       drainage sees it (a hill crowned for a castle, a valley ringed by ridges, two split peaks).</li>
 * </ul>
 *
 * With no realms none of this is bound, and the world is exactly as before.
 */
final class RealmTerrain implements ProvinceMosaic.Director, MacroField.Director, VolcanicWastes.Heroes {
    private static final String LANDFORM = "landform:", MACRO = "macro:", SHAPE = "shape:";
    /** Cells for placed macros, far past any ordinary one's (MacroField cells are 5000 blocks). */
    private static final int SITE_CELL = 0x40000000;

    private final RealmField realms;
    private final WorldField world;
    private final Map<String, Landform> landforms = new HashMap<>();
    private final Map<String, Macro> macros = new HashMap<>();
    private final Map<Long, List<MacroSite>> sites = new ConcurrentHashMap<>();
    private final Map<Long, List<VolcanicWastes.Volcano>> cones = new ConcurrentHashMap<>();

    /** The ground before any shape, for a part's own level (a castle hill's crown is set from it). */
    private final java.util.function.ToDoubleBiFunction<Double, Double> bare;
    private final Map<Long, Double> levels = new ConcurrentHashMap<>();
    private final ThreadLocal<boolean[]> measuring = ThreadLocal.withInitial(() -> new boolean[1]);
    private RealmSites landmarks;

    /** The landmark sites and sightlines (phase 3), laid over the shapes once set. */
    void sites(RealmSites s) {
        landmarks = s;
    }

    RealmSites sites() {
        return landmarks;
    }

    RealmTerrain(RealmField realms, WorldField world, List<Landform> landforms, List<Macro> macros,
                 java.util.function.ToDoubleBiFunction<Double, Double> bare) {
        this.realms = realms;
        this.bare = bare;
        this.world = world;
        for (Landform l : landforms) this.landforms.put(l.id(), l);
        for (Macro m : macros) this.macros.put(m.id(), m);
    }

    // ---- provinces ----

    @Override
    public Landform force(ProvinceMosaic mosaic, int cx, int cz, double x, double z) {
        RealmField.Realm r = realms.near(x, z, 0);
        if (r == null) return null;
        long cell = (((long) cx) << 32) ^ (cz & 0xFFFFFFFFL);
        // The province holding a part's heart is that part's; any other over a part goes to the nearest one.
        Landform best = null, heart = null;
        double bestEdge = 1.2, heartEdge = Double.MAX_VALUE;
        for (RealmField.Placed p : r.parts()) {
            String t = p.def().terrain();
            if (!t.startsWith(LANDFORM)) continue;
            Landform l = landforms.get(t.substring(LANDFORM.length()));
            if (l == null) continue;
            double e = p.edge(x, z);
            if (mosaic.cellOf(p.x(), p.z()) == cell && e < heartEdge) { // two hearts in one big province: the nearer
                heartEdge = e;
                heart = l;
            }
            if (e <= bestEdge) {
                bestEdge = e;
                best = l;
            }
        }
        if (heart != null) return heart;
        if (best != null) return best;
        String t = r.def().terrain();
        if (t.startsWith(LANDFORM) && r.edge(x, z) < 1.0) {
            Landform l = landforms.get(t.substring(LANDFORM.length()));
            if (l != null) return l;
        }
        return null;
    }

    @Override
    public boolean allows(Landform landform, double x, double z) {
        RealmField.Realm r = realms.near(x, z, 0);
        if (r == null || r.edge(x, z) >= 1.1) return true;
        String id = landform.id();
        return id.equals("lowlands") || id.equals("hills") || id.equals("highlands");
    }

    // ---- macros ----

    @Override
    public MacroSite forced(double x, double z) {
        RealmField.Realm r = realms.near(x, z, 0);
        if (r == null) return null;
        for (MacroSite s : sitesOf(r)) {
            if (Math.hypot(x - s.x(), z - s.z()) < s.reachBlocks() + 64) return s;
        }
        return null;
    }

    @Override
    public boolean blocks(double x, double z, double reach) {
        RealmField.Realm r = realms.near(x, z, reach);
        return r != null && Math.hypot(x - r.x(), z - r.z()) < r.reach() + reach;
    }

    private List<MacroSite> sitesOf(RealmField.Realm r) {
        return sites.computeIfAbsent(r.id(), k -> {
            List<MacroSite> out = new java.util.ArrayList<>();
            int n = 0;
            for (RealmField.Placed p : r.parts()) {
                n++;
                String t = p.def().terrain();
                if (!t.startsWith(MACRO)) continue;
                Macro kind = macros.get(t.substring(MACRO.length()));
                if (kind == null) continue;
                int cx = SITE_CELL | ((r.i() & 0xFFFF) << 8) | (n & 0xFF), cz = SITE_CELL | (r.j() & 0xFFFFFF);
                out.add(new MacroSite(kind, cx, cz, p.x(), p.z(), Math.max(p.r(), 1200), world.at(p.x(), p.z()), p.seed()));
            }
            return List.copyOf(out);
        });
    }

    // ---- volcanoes ----

    @Override
    public VolcanicWastes.Volcano near(double x, double z, double margin) {
        RealmField.Realm r = realms.near(x, z, margin);
        if (r == null) return null;
        for (VolcanicWastes.Volcano v : conesOf(r)) {
            if (Math.hypot(x - v.x(), z - v.z()) < v.radius() + margin) return v;
        }
        return null;
    }

    private List<VolcanicWastes.Volcano> conesOf(RealmField.Realm r) {
        return cones.computeIfAbsent(r.id(), k -> {
            List<VolcanicWastes.Volcano> out = new java.util.ArrayList<>();
            for (RealmField.Placed p : r.parts()) {
                if (!p.def().terrain().equals("landform:volcanic_wastes")) continue;
                double radius = Math.min(0.85 * p.r(), 1000);
                double u = unit(p.seed(), 1);
                out.add(new VolcanicWastes.Volcano(Long.MIN_VALUE ^ p.seed(), p.x(), p.z(), radius,
                        380 + 80 * u, radius * 0.12, 45 + 15 * unit(p.seed(), 2), 5, p.seed()));
            }
            return List.copyOf(out);
        });
    }

    // ---- shapes ----

    /**
     * The ground at (x, z) with the realm shapes over it. {@code datum} is the world's datum there (what
     * flattened ground settles toward), {@code cont} its continentalness: shapes stand on land only.
     */
    double shape(double x, double z, double height, double datum, double cont) {
        if (cont < -0.02 || measuring.get()[0]) return height;
        RealmField.Realm r = realms.near(x, z, 0);
        if (r == null) return height;
        double land = smoothstep(-0.02, 0.06, cont);
        double h = height;
        String rt = r.def().terrain();
        if (rt.startsWith(SHAPE)) h = realmShape(r, rt.substring(SHAPE.length()), x, z, h, datum);
        for (RealmField.Placed p : r.parts()) {
            String t = p.def().terrain();
            if (!t.startsWith(SHAPE)) continue;
            double d = p.edge(x, z);
            if (d > 1.6) continue;
            h = partShape(r, p, t.substring(SHAPE.length()), d, x, z, h, datum);
        }
        if (landmarks != null) h = landmarks.apply(r, x, z, h); // landmark pads and view lanes (phase 3)
        return lerp(land, height, h);
    }

    private double realmShape(RealmField.Realm r, String kind, double x, double z, double h, double datum) {
        if (!kind.equals("ring")) return h;
        double e = r.edge(x, z);
        if (e < 0.6 || e > 1.15) return h;
        // A jagged mountain ring just inside the rim, broken once where the gate is.
        double width = 0.085 * (1 + 0.35 * GradientNoise.noise2(r.seed() ^ 0x43L, x / 700.0, z / 700.0));
        double band = Math.exp(-Math.pow((e - 0.88) / width, 2));
        if (band < 0.01) return h;
        RealmField.Placed gate = r.part("gate");
        double gap = 1;
        if (gate != null) {
            double ga = Math.atan2(gate.z() - r.z(), gate.x() - r.x()), a = Math.atan2(z - r.z(), x - r.x());
            double da = Math.abs(Math.IEEEremainder(a - ga, Math.PI * 2));
            gap = smoothstep(0.07, 0.2, da);
        }
        // Teeth: sharp ridged peaks a few hundred blocks apart, crags on them.
        double ridge = 1 - Math.abs(Fractal.fbm(r.seed() ^ 0x41L, x / 160.0, z / 160.0, 3));
        double crag = Fractal.fbm(r.seed() ^ 0x42L, x / 38.0, z / 38.0, 2);
        double peak = 240 * (0.35 + 0.65 * ridge * ridge * ridge) + 22 * crag;
        return h + Math.max(0, peak) * band * gap;
    }

    private double partShape(RealmField.Realm r, RealmField.Placed p, String kind, double d, double x, double z,
                             double h, double datum) {
        double pr = p.r();
        switch (kind) {
            case "crown_hill": {
                // A broad hill with a flat crown 60 over the country round it, its sides easing out to the land.
                double flat = 1 - smoothstep(0.35, 1.1, d);
                if (flat <= 0) return h;
                double crown = level(p) + 60 + 1.5 * GradientNoise.noise2(p.seed(), x / 60.0, z / 60.0);
                return lerp(smoothstep(0, 1, flat), h, crown);
            }
            case "hidden_valley": {
                // A ring of ridges with one gap, facing the realm's heart; the floor inside kept calm.
                double a = Math.atan2(z - p.z(), x - p.x()), toward = Math.atan2(r.z() - p.z(), r.x() - p.x());
                double gap = smoothstep(0.18, 0.45, Math.abs(Math.IEEEremainder(a - toward, Math.PI * 2)));
                double ridge = 1 - Math.abs(Fractal.fbm(p.seed() ^ 0x51L, x / (pr * 0.35), z / (pr * 0.35), 3));
                double ring = Math.exp(-Math.pow((d - 0.9) / 0.16, 2)) * (0.6 + 0.4 * ridge);
                double inside = 1 - smoothstep(0.55, 0.8, d);
                double calm = lerp(inside * 0.7, h, datum + (h - datum) * 0.3);
                return calm + 130 * ring * gap;
            }
            case "twin_peaks":
                return h + peaks(r, p).lift(x, z);
            case "lake": {
                // A broad, calm hollow round a deeper bowl the drainage fills (see lake()).
                double hollow = 1 - smoothstep(0.45, 1.05, d);
                if (hollow <= 0) return h;
                double surface = level(p) - 4;
                double out = lerp(0.9 * smoothstep(0, 1, hollow), h, surface);
                double q = lakeQ(p, x, z);
                // The bowl rises steadily from its deepest to its shore: a dip near the edge (where the land
                // round it was lower) read to the drainage's flood as the lake spilling over the bump before it.
                if (q < 1) return surface - 3 - 14 * (1 - q * q);
                // A shore all round at the hollow's level at least, so the bowl holds its water (a low side
                // let the drainage breach it and run a gorge through).
                // At least 70-110 blocks wide however small the lake: a narrow one let rivers passing close by clip it.
                double c = lakeCore(p), q1 = Math.max(1.5, 1 + 70 / c), q2 = Math.max(1.8, 1 + 110 / c);
                return q < q2 ? Math.max(out, surface + 1.5 * (1 - smoothstep(q1, q2, q))) : out;
            }
            case "spire_knoll": {
                double q = d / 0.7;
                if (q >= 1) return h;
                double crag = 1 + 0.2 * Fractal.fbm(p.seed() ^ 0x71L, x / 30.0, z / 30.0, 2);
                return h + 210 * Math.pow(1 - q, 2.6) * crag;
            }
            case "mound": {
                double q = d / 0.75;
                return q >= 1 ? h : h + 26 * smoothstep(0, 1, 1 - q);
            }
            case "mounds": {
                // Barrows: low round mounds scattered over the part.
                double best = 0;
                for (int k = 0; k < 7; k++) {
                    double ang = unit(p.seed(), 10 + k) * Math.PI * 2, rad = Math.sqrt(unit(p.seed(), 20 + k)) * 0.75 * pr;
                    double bx = p.x() + Math.cos(ang) * rad, bz = p.z() + Math.sin(ang) * rad;
                    double br = 22 + 18 * unit(p.seed(), 30 + k);
                    double q = Math.hypot(x - bx, z - bz) / br;
                    if (q < 1) best = Math.max(best, (6 + 4 * unit(p.seed(), 40 + k)) * Math.sqrt(1 - q * q));
                }
                return h + best;
            }
            case "marsh": {
                // Flat wet ground a block over its water table, low hummocks on it; marshPool() sinks the pools.
                double flat = 1 - smoothstep(0.45, 1.1, d);
                if (flat <= 0) return h;
                double hummock = 0.6 * Math.max(0, GradientNoise.noise2(p.seed() ^ 0x5A1L, x / 9.0, z / 9.0));
                return lerp(smoothstep(0, 1, flat), h, marshLevel(p) + 1 + hummock);
            }
            case "pass": {
                double flat = 1 - smoothstep(0.5, 1.2, d);
                return flat <= 0 ? h : lerp(0.6 * flat, h, datum + (h - datum) * 0.3);
            }
            case "mesa": {
                // A sheer, flat-topped refuge rock.
                double top = 1 - smoothstep(0.78, 0.95, d);
                if (top <= 0) return h;
                return Math.max(h, level(p) + 55 + 4 * GradientNoise.noise2(p.seed(), x / 50.0, z / 50.0)) * top + h * (1 - top);
            }
            default:
                return h;
        }
    }

    /** A lake part's deep bowl: what the drainage fills (about half the part across; see lakeReach). */
    private static double lakeCore(RealmField.Placed p) {
        return Math.min(0.45 * p.r(), 330); // 330: the flood (60 cells) reaches past its widest lobe
    }

    /**
     * How far into a lake part's bowl (x, z) is: under 1 in the bowl, 1 to 1.7 its shore. The bowl's outline
     * has lobes, bays and a ragged edge (a perfect circle read as made), between 0.72 and 1.28 of lakeCore.
     */
    private static double lakeQ(RealmField.Placed p, double x, double z) {
        double a = Math.atan2(z - p.z(), x - p.x());
        double ph1 = (p.seed() & 0xFFFF) / 65536.0 * Math.PI * 2, ph2 = ((p.seed() >>> 16) & 0xFFFF) / 65536.0 * Math.PI * 2;
        double s = lakeCore(p);
        double wobble = 1 + 0.12 * Math.sin(2 * a + ph1) + 0.08 * Math.sin(3 * a + ph2)
                + 0.08 * GradientNoise.noise2(p.seed() ^ 0x1A3L, x / (0.35 * s), z / (0.35 * s));
        return Math.hypot(x - p.x(), z - p.z()) / (s * wobble);
    }

    /** Where a lake part's water is handed to the drainage: wide enough that one of its nodes (128 apart) lands in it. */
    private static double lakeSeed(RealmField.Placed p) {
        return Math.min(0.6 * lakeCore(p), Math.max(0.3 * lakeCore(p), 110));
    }

    /** On or round a realm lake part's bowl (out past its shore): no fjord trough may run here. */
    boolean lakeGuarded(double x, double z) {
        RealmField.Realm r = realms.near(x, z, 0);
        if (r == null) return false;
        for (RealmField.Placed p : r.parts()) {
            if (p.def().terrain().equals("shape:lake") && Math.hypot(x - p.x(), z - p.z()) < 2.2 * lakeCore(p)) return true;
        }
        return false;
    }

    /** How far the drainage lowers its routing height at (x, z): a funnel into a realm lake, so the rivers round it run in, not across. */
    double lakeFunnel(double x, double z) {
        RealmField.Realm r = realms.near(x, z, 0);
        if (r == null) return 0;
        for (RealmField.Placed p : r.parts()) {
            if (!p.def().terrain().equals("shape:lake")) continue;
            // Inside the bowl only (its narrowest is 0.72 of lakeCore): further out it dragged rivers from lower
            // valleys up into the lake.
            double c = lakeCore(p), d = Math.hypot(x - p.x(), z - p.z());
            if (d < 0.7 * c) return 25 * Math.pow(1 - d / (0.7 * c), 2);
            // Round the shore a ridge instead, for routing only: a low basin outside was routed out over the
            // shore and through the lake, and the lake had to sink to its level. Rivers from higher ground still come in.
            double mid = Math.max(1.3 * c, c + 60), half = Math.max(0.6 * c, 80);
            double ring = 1 - Math.abs(d - mid) / half;
            if (ring > 0) return -40 * ring;
        }
        return 0;
    }

    /** How many 8-block lake cells out the drainage floods a held lake seeded at (x, z): past a realm lake's bowl. */
    int lakeReach(double x, double z) {
        RealmField.Realm r = realms.near(x, z, 0);
        if (r == null) return 0;
        for (RealmField.Placed p : r.parts()) {
            if (!p.def().terrain().equals("shape:lake")) continue;
            if (Math.hypot(x - p.x(), z - p.z()) < lakeCore(p)) return (int) Math.ceil(1.45 * lakeCore(p) / 8);
        }
        return 0;
    }

    /** A marsh part's water table: a block under its flat ground. */
    private double marshLevel(RealmField.Placed p) {
        return Math.max(AtlasCore.SEA_LEVEL + 1, Math.floor(level(p)) - 2);
    }

    /**
     * A marsh's pools at (x, z), on ground {@code h} after the rivers: {new ground, water}, or null. Only on the
     * marsh's own flat ground (a block over the water table, so every pool's shore holds it), clear of rivers.
     */
    double[] marshPool(double x, double z, double h) {
        if (measuring.get()[0]) return null;
        RealmField.Realm r = realms.near(x, z, 0);
        if (r == null) return null;
        for (RealmField.Placed p : r.parts()) {
            if (!p.def().terrain().equals(SHAPE + "marsh")) continue;
            double d = p.edge(x, z);
            if (d > 0.42) continue; // inside the fully flat middle (flat to 0.45): past it the ground eases down below the water
            double level = marshLevel(p);
            if (h < level + 1 - 0.05 || h > level + 1.7) return null; // a river's bank, or not the flat
            double m = GradientNoise.noise2(p.seed() ^ 0x5A2L, x / 22.0, z / 22.0) + 0.5 * GradientNoise.noise2(p.seed() ^ 0x5A3L, x / 7.0, z / 7.0);
            double thr = 0.05 + 0.6 * smoothstep(0.28, 0.42, d);
            if (m <= thr) return null;
            return new double[] {level - Math.min(2.5, 0.4 + 6 * (m - thr)), level + 0.85};
        }
        return null;
    }

    /**
     * The water a lake part's bowl holds at (x, z) on the ground before rivers, or NaN: the drainage takes
     * it as a lake the terrain holds and fills the bowl by its own rules (as a Great Plateau's lake).
     */
    double lake(double x, double z) {
        if (measuring.get()[0]) return Double.NaN;
        RealmField.Realm r = realms.near(x, z, 0);
        if (r == null) return Double.NaN;
        for (RealmField.Placed p : r.parts()) {
            if (!p.def().terrain().equals("shape:lake")) continue;
            if (Math.hypot(x - p.x(), z - p.z()) < lakeSeed(p)) return level(p) - 4 - 1.5;
        }
        return Double.NaN;
    }

    /** The part's own ground level: the mean of the bare ground at its heart and round it. */
    private double level(RealmField.Placed p) {
        Double v = levels.get(p.seed());
        if (v != null) return v;
        boolean[] m = measuring.get();
        m[0] = true;
        double sum = 0;
        try {
            sum += 2 * bare.applyAsDouble(p.x(), p.z());
            for (int k = 0; k < 8; k++) {
                double a = k * Math.PI / 4;
                sum += bare.applyAsDouble(p.x() + Math.cos(a) * p.r() * 0.6, p.z() + Math.sin(a) * p.r() * 0.6);
            }
        } finally {
            m[0] = false;
        }
        double level = Math.max(AtlasCore.SEA_LEVEL + 4, sum / 10);
        levels.put(p.seed(), level);
        return level;
    }

    private final Map<Long, TwinPeaks> peaks = new ConcurrentHashMap<>();

    private TwinPeaks peaks(RealmField.Realm r, RealmField.Placed p) {
        return peaks.computeIfAbsent(p.seed(), k -> new TwinPeaks(r, p));
    }

    /**
     * The 3D carve over (x, z), or null: what a shape needs that a heightmap can't make (the twin peaks'
     * cleft and the undercuts under their ledges). {@code ground}: the ground before the shapes.
     */
    BiomeKind biome(double x, double z, BiomeKind biome, double cont) {
        if (cont < -0.02 || measuring.get()[0]) return biome;
        RealmField.Realm r = realms.near(x, z, 0);
        if (r == null) return biome;
        for (RealmField.Placed p : r.parts()) {
            if (!p.def().terrain().equals(SHAPE + "twin_peaks") || p.edge(x, z) > 1.6) continue;
            // Bare rock and grassy ledges, not forest: the woods would hide the strata and fill the cleft.
            if (peaks(r, p).onMountain(x, z)) return BiomeKind.MEADOW;
        }
        return biome;
    }

    Sculpt sculpt(double x, double z, double ground, double cont) {
        if (cont < -0.02 || measuring.get()[0]) return null;
        RealmField.Realm r = realms.near(x, z, 0);
        if (r == null) return null;
        for (RealmField.Placed p : r.parts()) {
            if (!p.def().terrain().equals(SHAPE + "twin_peaks") || p.edge(x, z) > 1.6) continue;
            Sculpt sc = peaks(r, p).sculpt(x, z, ground);
            if (sc != null) return sc;
        }
        return null;
    }

    private static double unit(long seed, int k) {
        return (GradientNoise.hash(seed, k, 3) >>> 11) * 0x1.0p-53;
    }
}
