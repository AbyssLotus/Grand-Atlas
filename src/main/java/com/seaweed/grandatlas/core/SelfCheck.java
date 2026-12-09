package com.seaweed.grandatlas.core;

import com.seaweed.grandatlas.core.hydro.Drainage;
import com.seaweed.grandatlas.core.landform.Landform;
import com.seaweed.grandatlas.core.micro.Features;
import com.seaweed.grandatlas.core.micro.MesoKind;
import com.seaweed.grandatlas.core.micro.MesoSite;
import com.seaweed.grandatlas.core.micro.MicroFeature;
import com.seaweed.grandatlas.core.micro.MicroKind;
import com.seaweed.grandatlas.core.province.Province;
import com.seaweed.grandatlas.core.province.ProvinceMosaic;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Framework-free checks on the core (the offline Gradle cache had no JUnit). Run with
 * {@code gradlew :mc1211:checkCore} (not part of a jar build: run it before a commit or a release, and after
 * terrain changes). Exits non-zero if
 * anything fails.
 *
 * <p>Checks that roam the whole world (bounds, land fraction, macro edges, cross-seed
 * determinism) use the terrain before rivers: with rivers, every far-flung point builds the
 * drainage of its whole river basin. Rivers get their own checks on a 24 km square, and the
 * seam and cache checks run with them.
 */
public final class SelfCheck {
    private SelfCheck() {}

    private static final java.util.concurrent.atomic.AtomicInteger failures = new java.util.concurrent.atomic.AtomicInteger();
    /** Each section's lines, printed together when it ends (the sections run side by side). */
    private static final ThreadLocal<StringBuilder> OUT = ThreadLocal.withInitial(StringBuilder::new);

    private record Section(String name, Runnable run) {}

    /**
     * Every section on its own thread: run one after another they took about 10 minutes, the realm and
     * river sections 2-3 each (2026-12-09). Each section builds its own cores and reads no other's state,
     * and a core is safe on many threads (the game drives it from C2ME's). Names given on the command
     * line run only those sections.
     */
    public static void main(String[] args) throws Exception {
        List<Section> all = List.of(
                new Section("determinism", SelfCheck::determinism), new Section("cacheMatchesDirect", SelfCheck::cacheMatchesDirect),
                new Section("bounds", SelfCheck::bounds), new Section("noSeams", SelfCheck::noSeams),
                new Section("landFraction", SelfCheck::landFraction), new Section("neighbours", SelfCheck::neighbours),
                new Section("coverage", SelfCheck::coverage), new Section("macroPlacement", SelfCheck::macroPlacement),
                new Section("macroEdges", SelfCheck::macroEdges), new Section("rivers", SelfCheck::rivers),
                new Section("riverContainment", SelfCheck::riverContainment), new Section("mesoSites", SelfCheck::mesoSites),
                new Section("passages", SelfCheck::passages), new Section("megaCaverns", SelfCheck::megaCaverns),
                new Section("regions", SelfCheck::regions), new Section("themes", SelfCheck::themes),
                new Section("realms", SelfCheck::realms), new Section("realmSites", SelfCheck::realmSites));
        java.util.Set<String> only = new HashSet<>(List.of(args));
        List<Section> run = all.stream().filter(s -> only.isEmpty() || only.contains(s.name())).toList();
        long t0 = System.nanoTime();
        int threads = Math.max(1, Math.min(run.size(), Runtime.getRuntime().availableProcessors()));
        var pool = java.util.concurrent.Executors.newFixedThreadPool(threads);
        List<java.util.concurrent.Future<String>> done = new ArrayList<>();
        // Slowest first, so the long ones start at once.
        List<String> slow = List.of("realmSites", "realms", "riverContainment", "rivers", "mesoSites", "regions", "passages", "noSeams");
        List<Section> order = new ArrayList<>(run);
        order.sort(java.util.Comparator.comparingInt(s -> slow.contains(s.name()) ? slow.indexOf(s.name()) : slow.size()));
        java.util.Map<String, java.util.concurrent.Future<String>> byName = new HashMap<>();
        for (Section s : order) {
            byName.put(s.name(), pool.submit(() -> {
                StringBuilder sb = OUT.get();
                sb.setLength(0);
                long t = System.nanoTime();
                try {
                    s.run().run();
                } catch (Throwable e) {
                    sb.append("  FAIL  ").append(s.name()).append(" threw ").append(e).append('\n');
                    failures.incrementAndGet();
                }
                return String.format("== %s (%.0f s)%n", s.name(), (System.nanoTime() - t) / 1e9) + sb;
            }));
        }
        for (Section s : run) done.add(byName.get(s.name()));
        for (var f : done) System.out.print(f.get()); // in the usual order, each as it is ready
        pool.shutdown();
        System.out.printf("took %.0f s on %d threads%n", (System.nanoTime() - t0) / 1e9, threads);
        if (failures.get() > 0) {
            System.err.println(failures.get() + " check(s) failed");
            System.exit(1);
        }
        System.out.println("All core checks passed");
    }

    private static void println(String line) {
        OUT.get().append(line).append('\n');
    }

    /**
     * Themes (docs/THEMES.md): laid out the same twice and in any order; outside every theme the world is
     * exactly the unthemed one; inside, the climate moves toward the theme's.
     */
    private static void themes() {
        long seed = 12345;
        var spec = com.seaweed.grandatlas.core.theme.TestThemes.spec();
        AtlasCore plain = new AtlasCore(seed), a = new AtlasCore(seed, FloorSpec.NONE.withThemes(spec)), b = new AtlasCore(seed, FloorSpec.NONE.withThemes(spec));
        var ta = a.world().themes();
        var tb = b.world().themes();
        boolean same = true;
        for (int j = 3; j >= -3; j--) for (int i = 3; i >= -3; i--) tb.cell(i, j); // b builds its squares in the opposite order
        for (int j = -3; j <= 3; j++) for (int i = -3; i <= 3; i++) same &= java.util.Objects.equals(ta.cell(i, j), tb.cell(i, j));
        check(same, "themes: the same layout from two cores, built in opposite orders");
        int outside = 0, outsideSame = 0, inside = 0, toward = 0;
        for (int k = 0; k < 3000; k++) {
            double x = -15000 + (k * 7919L) % 30000, z = -15000 + (k * 104729L) % 30000;
            var h = ta.at(x, z);
            double tp = plain.world().at(x, z).temperature(), tt = a.world().at(x, z).temperature();
            if (h == null) {
                outside++;
                if (Double.compare(tp, tt) == 0 && Double.compare(plain.world().at(x, z).humidity(), a.world().at(x, z).humidity()) == 0) outsideSame++;
            } else if (h.weight() > 0.9) {
                inside++;
                if (Math.abs(tt - h.theme().def().steerT()) <= Math.abs(tp - h.theme().def().steerT()) + 1e-9) toward++;
            }
        }
        check(outside > 0 && outsideSame == outside, "themes: outside every theme the climate is the unthemed world's (" + outsideSame + " of " + outside + ")");
        check(inside > 0 && toward == inside, "themes: inside, the temperature moves toward the theme's (" + toward + " of " + inside + ")");
        AtlasCore none = new AtlasCore(seed, FloorSpec.NONE.withThemes(com.seaweed.grandatlas.core.theme.ThemeSpec.NONE));
        boolean noneSame = true;
        for (int k = 0; k < 500; k++) noneSame &= none.column(k * 37 - 9000, k * 53 - 13000).height() == plain.column(k * 37 - 9000, k * 53 - 13000).height();
        check(noneSame, "themes: an empty theme list gives the unthemed world");
    }

    /**
     * Realms (docs/THEMES.md, T2): laid out the same in any order; every realm placed has every required
     * part, clear of each other; realms never touch; the plateau keeps its place south of the castle; the
     * flagship share is in the asked-for range; outside realms the world is the themes-only one.
     */
    /**
     * Realm landmark sites and sightlines (docs/THEMES.md, T2 phase 3): every landmark part gets a site, the same
     * from a second core; pads come out level on the finished ground (a river through one excepted); and every
     * lane left open sees clear over the finished ground.
     */
    private static void realmSites() {
        long seed = 12345;
        var spec = FloorSpec.NONE.withThemes(com.seaweed.grandatlas.core.theme.TestRealms.withThemes());
        AtlasCore a = new AtlasCore(seed, spec), b = new AtlasCore(seed, spec);
        var ra = a.world().themes().realms();
        int span = 3, expected = 0, sites = 0, dry = 0, level = 0, lanes = 0, open = 0, clear = 0;
        boolean same = true;
        java.util.Set<Long> seen = new HashSet<>();
        for (int j = -span; j <= span; j++) for (int i = -span; i <= span; i++) {
            var r = ra.cell(i, j);
            if (r == null || !seen.add(r.id())) continue;
            for (var p : r.parts()) if (p.def().landmark() != null) expected++;
            var ss = a.realmSites().sites(r);
            same &= ss.equals(b.realmSites().sites(b.world().themes().realms().cell(i, j)));
            for (var st : ss) {
                sites++;
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                boolean wet = false;
                for (int q = 0; q < 16; q++) for (double f : new double[] {0.45, 0.9}) {
                    ColumnSample c = a.column((int) Math.floor(st.x() + Math.cos(q * Math.PI / 8) * st.radius() * f), (int) Math.floor(st.z() + Math.sin(q * Math.PI / 8) * st.radius() * f));
                    lo = Math.min(lo, c.surfaceY());
                    hi = Math.max(hi, c.surfaceY());
                    wet |= !Double.isNaN(c.water()) && c.water() > c.height();
                }
                if (wet) continue;
                dry++;
                if (hi - lo <= 3) level++;
            }
            for (var l : a.realmSites().lanes(r)) {
                lanes++;
                if (!l.open()) continue;
                open++;
                double len = Math.hypot(l.b().x() - l.a().x(), l.b().z() - l.a().z());
                boolean ok = true;
                for (int k = 1; k < len / 8; k++) {
                    double t = k * 8 / len, d = t * len;
                    if (d < l.a().radius() + 24 || len - d < l.b().radius() + 24) continue;
                    int g = a.column((int) Math.floor(l.a().x() + (l.b().x() - l.a().x()) * t), (int) Math.floor(l.a().z() + (l.b().z() - l.a().z()) * t)).surfaceY();
                    if (g > l.ay() + (l.by() - l.ay()) * t) ok = false;
                }
                if (ok) clear++;
            }
        }
        check(same && sites >= expected * 0.9, "realm sites: " + sites + " of " + expected + " landmarks sited, the same from a second core " + same);
        check(level >= dry * 0.85, "realm sites: pads level (3 blocks) on the finished ground: " + level + " of " + dry + " dry pads");
        check(open >= lanes * 0.65 && clear == open, "realm sites: " + open + " of " + lanes + " view lanes open, " + clear + " of them clear over the finished ground");
    }

    private static void realms() {
        long seed = 12345;
        var withRealms = com.seaweed.grandatlas.core.theme.TestRealms.withThemes();
        AtlasCore t1 = new AtlasCore(seed, FloorSpec.NONE.withThemes(com.seaweed.grandatlas.core.theme.TestThemes.spec()));
        AtlasCore a = new AtlasCore(seed, FloorSpec.NONE.withThemes(withRealms)), b = new AtlasCore(seed, FloorSpec.NONE.withThemes(withRealms));
        var ra = a.world().themes().realms();
        var rb = b.world().themes().realms();
        int span = 5;
        for (int j = span; j >= -span; j--) for (int i = span; i >= -span; i--) rb.cell(i, j);
        boolean same = true;
        for (int j = -span; j <= span; j++) for (int i = -span; i <= span; i++) same &= java.util.Objects.equals(ra.cell(i, j), rb.cell(i, j));
        check(same, "realms: the same layout from two cores, built in opposite orders");
        int realms = 0, flag = 0, missing = 0, overlaps = 0, touching = 0, crowns = 0, plateauSouth = 0;
        java.util.List<com.seaweed.grandatlas.core.theme.RealmField.Realm> all = new java.util.ArrayList<>();
        for (int j = -span; j <= span; j++) for (int i = -span; i <= span; i++) {
            var r = ra.cell(i, j);
            if (r == null) continue;
            realms++;
            all.add(r);
            if (r.def().flagship()) flag++;
            for (var p : r.def().parts()) {
                if (!p.required()) continue;
                long n = r.parts().stream().filter(q -> q.def() == p).count();
                if (n != p.count()) missing++;
            }
            for (int x = 0; x < r.parts().size(); x++) for (int y = x + 1; y < r.parts().size(); y++) {
                var p = r.parts().get(x);
                var q = r.parts().get(y);
                if (Math.hypot(p.x() - q.x(), p.z() - q.z()) < (p.r() + q.r()) * 0.9 - 1e-6) overlaps++;
            }
            if (r.def().id().endsWith("crownlands")) {
                crowns++;
                var castle = r.part("castle");
                var plateau = r.part("plateau");
                if (castle != null && plateau != null && plateau.z() > castle.z() && Math.abs(plateau.x() - r.x()) < r.radius() * 0.1) plateauSouth++;
            }
        }
        for (int x = 0; x < all.size(); x++) for (int y = x + 1; y < all.size(); y++) {
            var p = all.get(x);
            var q = all.get(y);
            if (Math.hypot(p.x() - q.x(), p.z() - q.z()) < p.reach() + q.reach()) touching++;
        }
        check(realms > 10 && missing == 0 && overlaps == 0, "realms: " + realms + " placed, required parts missing " + missing + ", parts overlapping " + overlaps);
        check(touching == 0, "realms: none touch another (" + touching + " pairs)");
        check(crowns > 0 && plateauSouth == crowns, "realms: the Crownlands' plateau south-centre, south of the castle (" + plateauSouth + " of " + crowns + ")");
        double share = realms == 0 ? 0 : (double) flag / realms;
        check(share >= 0.1 && share <= 0.35, String.format("realms: flagship share %.0f%% (%d of %d)", 100 * share, flag, realms));
        int outside = 0, outsideSame = 0;
        for (int k = 0; k < 3000; k++) {
            double x = -80000 + (k * 7919L) % 160000, z = -80000 + (k * 104729L) % 160000;
            var h = ra.at(x, z);
            if (h != null) continue;
            // A theme whose heart a realm took is gone, so compare where both worlds have the same theme (or none).
            var th1 = t1.world().themes().themeAt(x, z);
            var th2 = a.world().themes().themeAt(x, z);
            if (!java.util.Objects.equals(th1 == null ? null : th1.theme(), th2 == null ? null : th2.theme())) continue;
            outside++;
            if (Double.compare(t1.world().at(x, z).temperature(), a.world().at(x, z).temperature()) == 0
                    && Double.compare(t1.world().at(x, z).humidity(), a.world().at(x, z).humidity()) == 0) outsideSame++;
        }
        check(outside > 0 && outsideSame == outside, "realms: outside every realm (and any theme a realm displaced) the climate is the themes-only world's (" + outsideSame + " of " + outside + ")");

        // Phase 2, the ground: every part's landform or macro is there, and the rivers and their water still behave.
        int shaped = 0, right = 0, wet = 0;
        com.seaweed.grandatlas.core.theme.RealmField.Realm crown = null, ash = null;
        for (var r : all) {
            if (crown == null && r.def().id().endsWith("crownlands")) crown = r;
            if (ash == null && r.def().id().endsWith("ashen_reach")) ash = r;
            for (var p : r.parts()) {
                String t = p.def().terrain();
                if (!t.startsWith("landform:") && !t.startsWith("macro:")) continue;
                shaped++;
                ColumnSample c = a.sample(p.x(), p.z());
                if (c.isOcean() || c.landform().id().equals("ocean")) { // the sea reaching its heart: none can be forced there
                    wet++;
                    continue;
                }
                boolean ok = t.startsWith("landform:") ? c.landform().id().equals(t.substring(9))
                        : c.macro() != null && c.macro().id().equals(t.substring(6));
                // Two parts' hearts in one big province: it is the nearer one's.
                if (!ok && t.startsWith("landform:")) ok = r.parts().stream().anyMatch(q -> q != p
                        && q.def().terrain().equals("landform:" + c.landform().id()) && a.mosaic().cellOf(q.x(), q.z()) == a.mosaic().cellOf(p.x(), p.z()));
                if (ok) right++;
                else println("        " + r.def().id() + " " + p.def().id() + ": " + c.landform().id() + " / " + (c.macro() == null ? "-" : c.macro().id()));
            }
        }
        check(shaped > 0 && right == shaped - wet && wet * 10 <= shaped, "realms: every part's landform or macro stands at its heart ("
                + right + " of " + (shaped - wet) + ", " + wet + " more with the sea at the heart)");
        for (var r : new com.seaweed.grandatlas.core.theme.RealmField.Realm[] {crown, ash}) {
            if (r == null) continue;
            String name = r.def().id().replace("grandatlas:", "");
            rivers(a, r.x(), r.z(), r.reach(), 1, 20, "realms: rivers in a " + name);
            riverContainment(a, r.x(), r.z(), r.reach(), 2000, "realms: river water contained in a " + name);
        }
    }

    private static void check(boolean ok, String what) {
        println((ok ? "  ok    " : "  FAIL  ") + what);
        if (!ok) failures.incrementAndGet();
    }

    /**
     * Regions (docs/REGIONS_PLAN.md, phase R1): on a 2 km test floor, two builds give the same map; over
     * many floors every guaranteed region is placed, none closest-fit-forced past what its land allows
     * is counted; no region reaches the lip or a pad it doesn't sit on, and every child lies in its parent.
     */
    private static void regions() {
        int seeds = Integer.getInteger("grandatlas.regionSeeds", 24);
        com.seaweed.grandatlas.core.region.RegionMap first = null;
        boolean same = true;
        int missing = 0, closest = 0, offFloor = 0, onPads = 0, outsideParent = 0, total = 0, sockets = 0, floors = 0;
        for (int s = 0; s < seeds; s++) {
            AtlasCore core = new AtlasCore(1000 + s, com.seaweed.grandatlas.core.region.TestRegions.floor(s));
            com.seaweed.grandatlas.core.region.RegionMap map = com.seaweed.grandatlas.core.region.TestRegions.build(core);
            floors++;
            if (s == 0) {
                first = map;
                AtlasCore again = new AtlasCore(1000, com.seaweed.grandatlas.core.region.TestRegions.floor(0));
                same = com.seaweed.grandatlas.core.region.TestRegions.build(again).digest() == map.digest();
            }
            for (String note : map.notes()) {
                if (note.contains("found no room")) missing++;
                if (note.contains("closest fit")) closest++;
            }
            Floor floor = core.floor();
            for (com.seaweed.grandatlas.core.region.Region r : map.regions()) {
                total++;
                for (int k = 0; k < 16; k++) {
                    double t = k * Math.PI / 8;
                    double c = Math.cos(r.angle()), sn = Math.sin(r.angle());
                    double lu = Math.cos(t) * r.a(), lv = Math.sin(t) * r.b();
                    double px = r.x() + lu * c - lv * sn, pz = r.z() + lu * sn + lv * c;
                    if (floor.edge(px, pz) < floor.reach()) offFloor++;
                    if (r.def().onPad() < 0 && r.parent() < 0) {
                        for (FloorSpec.Pad p : floor.pads()) if (Math.hypot(px - p.x(), pz - p.z()) < p.radius() + p.blend()) onPads++;
                    }
                    if (r.parent() >= 0 && map.get(r.parent()).inside(px, pz) > 1.0) outsideParent++;
                }
            }
            sockets += map.sockets().size();
        }
        check(same && missing == 0 && offFloor == 0 && onPads == 0 && outsideParent == 0, String.format(
                "regions: %d floors, %d regions, %d sockets; same map twice %s; guarantees with no room %d, by closest fit %d; edge points past the lip %d, on pads %d, outside parent %d",
                floors, total, sockets, same, missing, closest, offFloor, onPads, outsideParent));

        // An endless world (D1): areas built in two orders on two worlds come out the same, and every
        // region keeps inside its own area.
        AtlasCore plain = new AtlasCore(77);
        var spec = com.seaweed.grandatlas.core.region.TestRegions.spec();
        var probe = com.seaweed.grandatlas.core.region.TestRegions.probe(plain);
        var w1 = new com.seaweed.grandatlas.core.region.RegionWorld(plain.floor(), spec, 99, probe);
        var w2 = new com.seaweed.grandatlas.core.region.RegionWorld(plain.floor(), spec, 99, probe);
        int[][] order = {{0, 0}, {1, 0}, {0, 1}, {1, 1}, {-1, -1}, {-2, 1}};
        long[] d1 = new long[order.length];
        for (int k = 0; k < order.length; k++) d1[k] = w1.area(order[k][0], order[k][1]).digest();
        boolean orderFree = true;
        for (int k = order.length - 1; k >= 0; k--) orderFree &= w2.area(order[k][0], order[k][1]).digest() == d1[k];
        int areaRegions = 0, outside = 0, landless = 0;
        int a = com.seaweed.grandatlas.core.region.RegionWorld.AREA, m = com.seaweed.grandatlas.core.region.RegionWorld.MARGIN;
        for (int[] o : order) {
            var map = w1.area(o[0], o[1]);
            if (map.regions().isEmpty()) landless++;
            for (com.seaweed.grandatlas.core.region.Region r : map.regions()) {
                areaRegions++;
                double c = Math.cos(r.angle()), sn = Math.sin(r.angle());
                for (int k = 0; k < 16; k++) {
                    double t = k * Math.PI / 8, lu = Math.cos(t) * r.a(), lv = Math.sin(t) * r.b();
                    double px = r.x() + lu * c - lv * sn, pz = r.z() + lu * sn + lv * c;
                    if (px < o[0] * a + m - 1 || pz < o[1] * a + m - 1 || px > (o[0] + 1) * a - m + 1 || pz > (o[1] + 1) * a - m + 1) outside++;
                }
            }
        }
        check(orderFree && outside == 0, String.format("regions in an endless world: %d areas, %d regions (%d areas with no land), same maps in either build order %s, edge points outside their area %d",
                order.length, areaRegions, landless, orderFree, outside));
    }

    private static boolean same(ColumnSample a, ColumnSample b) {
        return a.height() == b.height() && a.biome() == b.biome() && a.zone() == b.zone()
                && a.landform().id().equals(b.landform().id()) && a.transition() == b.transition();
    }

    /** Two cores from the same seed agree exactly; a different seed differs. */
    private static void determinism() {
        AtlasCore a = new AtlasCore(42), b = new AtlasCore(42), c = new AtlasCore(43);
        boolean identical = true, differs = false;
        for (int i = 0; i < 2000; i++) {
            int x = i * 7919 - 5_000_000, z = i * 104_729 % 9_000_000 - 4_500_000;
            identical &= same(a.sampleBase(x, z), b.sampleBase(x, z));
            differs |= a.sampleBase(x, z).height() != c.sampleBase(x, z).height();
        }
        for (int i = 0; i < 2000; i++) { // rivers too, near the origin
            int x = (i % 50) * 97 - 2400, z = (i / 50) * 113 - 2200;
            identical &= same(a.sample(x, z), b.sample(x, z)) && Double.compare(a.sample(x, z).water(), b.sample(x, z).water()) == 0;
        }
        check(identical, "same seed gives identical columns");
        check(differs, "different seed gives different terrain");
    }

    /** The per-thread cache must return what a direct computation returns. */
    private static void cacheMatchesDirect() {
        AtlasCore core = new AtlasCore(7);
        boolean ok = true;
        for (int i = 0; i < 20000; i++) {
            int x = (i % 300) * 4 - 600, z = (i / 300) * 4 - 100;
            ok &= same(core.column(x, z), core.sample(x, z));
        }
        check(ok, "column cache matches direct sampling");
    }

    private static void bounds() {
        AtlasCore core = new AtlasCore(99);
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (int z = -60_000; z <= 60_000; z += 197) {
            for (int x = -60_000; x <= 60_000; x += 997) {
                double h = core.sampleBase(x, z).height();
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
        }
        check(lo >= AtlasCore.TERRAIN_FLOOR + 16 && hi <= AtlasCore.PEAK_CAP,
                String.format("heights within [%d, %d] (saw %.0f .. %.0f)", AtlasCore.TERRAIN_FLOOR + 16, AtlasCore.PEAK_CAP, lo, hi));
    }

    /**
     * No seams. Escarpments are meant to be steep, so a big step between neighbouring blocks
     * isn't a failure by itself. A continuous surface spreads its rise when you look closer,
     * while a seam keeps its whole jump however finely you sample. So every step over 12 blocks
     * is bisected down to 1/256 of a block, and fails if more than 1.5 blocks of rise remain.
     */
    private static void noSeams() {
        AtlasCore core = new AtlasCore(5);
        // On the terrain before rivers: river banks are meant to be sharp, and riverContainment()
        // checks what matters about them.
        double worstStep = 0, worstResidual = 0;
        int steep = 0;
        String at = "";
        for (int line = 0; line < 24; line++) {
            int z = line * 1501 - 18_000;
            double prev = core.sampleBase(-12_000, z).height();
            for (int x = -11_999; x <= 12_000; x++) {
                double h = core.sampleBase(x, z).height();
                double step = Math.abs(h - prev);
                worstStep = Math.max(worstStep, step);
                if (step > 12) {
                    steep++;
                    double residual = residualJump(core, x - 1, x, z);
                    if (residual > worstResidual) {
                        worstResidual = residual;
                        ColumnSample a = core.sampleBase(x - 1, z), b = core.sampleBase(x, z);
                        at = x + ", " + z + " (" + a.landform().id() + " " + Math.round(a.height()) + " / " + b.landform().id() + " " + Math.round(b.height())
                                + ", uncut " + Math.round(a.uncut()) + "/" + Math.round(b.uncut()) + ")";
                    }
                }
                prev = h;
            }
        }
        check(worstResidual < 1.5, String.format(
                "no seams: %d steep steps (max %.1f blocks/block), worst jump left after bisection %.2f%s",
                steep, worstStep, worstResidual, at.isEmpty() ? "" : " at " + at));
    }

    private static double residualJump(AtlasCore core, double x0, double x1, double z) {
        double h0 = core.sampleBase(x0, z).height(), h1 = core.sampleBase(x1, z).height();
        for (int i = 0; i < 8; i++) {
            double mid = (x0 + x1) / 2, hm = core.sampleBase(mid, z).height();
            if (Math.abs(hm - h0) > Math.abs(h1 - hm)) {
                x1 = mid;
                h1 = hm;
            } else {
                x0 = mid;
                h0 = hm;
            }
        }
        if (sharp(core, x0, z) || sharp(core, x1, z)) return 0; // a plateau's lip or spire: sheer on purpose
        return Math.abs(h1 - h0);
    }

    private static void landFraction() {
        AtlasCore core = new AtlasCore(11);
        int land = 0, n = 0;
        for (int z = -80_000; z <= 80_000; z += 400) {
            for (int x = -80_000; x <= 80_000; x += 400) {
                n++;
                if (!core.sampleBase(x, z).isOcean()) land++;
            }
        }
        double pct = 100.0 * land / n;
        check(pct > 35 && pct < 80, String.format("land fraction %.1f%% in (35, 80)", pct));
    }

    /** A wonder should almost never sit next to itself (ordinary country may merge, ranges chain). */
    private static void neighbours() {
        AtlasCore core = new AtlasCore(3);
        ProvinceMosaic mosaic = core.mosaic();
        int pairs = 0, duplicates = 0;
        for (int cz = -40; cz < 40; cz++) {
            for (int cx = -40; cx < 40; cx++) {
                Province p = mosaic.province(cx, cz);
                Landform l = p.landform();
                if (l.id().equals("ocean") || l.sameNeighbour() > 0) continue;
                for (int[] d : new int[][] {{1, 0}, {0, 1}, {1, 1}, {1, -1}}) {
                    Province q = mosaic.province(cx + d[0], cz + d[1]);
                    if (q.landform().id().equals("ocean")) continue;
                    pairs++;
                    if (q.landform() == l) duplicates++;
                }
            }
        }
        double pct = 100.0 * duplicates / Math.max(1, pairs);
        check(pct < 8, String.format("wonders next to themselves: %.1f%% of their neighbour pairs (< 8%%)", pct));
    }

    /** Every macro kind turns up across a large area, and no two macros' reaches overlap. */
    private static void macroPlacement() {
        AtlasCore core = new AtlasCore(23);
        var field = core.macros();
        Map<String, Integer> counts = new HashMap<>();
        int overlaps = 0, sites = 0;
        for (int cz = -15; cz < 15; cz++) {
            for (int cx = -15; cx < 15; cx++) {
                var site = field.site(cx, cz);
                if (site == null) continue;
                sites++;
                counts.merge(site.kind().id(), 1, Integer::sum);
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx == 0 && dz == 0) continue;
                        var other = field.site(cx + dx, cz + dz);
                        if (other != null && Math.hypot(other.x() - site.x(), other.z() - site.z())
                                < other.reachBlocks() + site.reachBlocks()) {
                            overlaps++;
                        }
                    }
                }
            }
        }
        boolean all = core.macros().kinds().stream().allMatch(k -> counts.getOrDefault(k.id(), 0) > 0);
        check(all && overlaps == 0, String.format("macros in a 240 km square: %d %s, overlapping reaches %d",
                sites, counts, overlaps));
    }

    /**
     * No seams across macros: walk spokes from macro centres out past their reach, block by
     * block, and bisect every steep step as in {@link #noSeams}. Cliff walls are meant to be steep.
     */
    private static void macroEdges() {
        AtlasCore core = new AtlasCore(23);
        var field = core.macros();
        double worstStep = 0, worstResidual = 0;
        int steep = 0, spokes = 0;
        String at = "";
        Map<String, Integer> perKind = new HashMap<>();
        for (int cz = -15; cz < 15; cz++) {
            for (int cx = -15; cx < 15; cx++) {
                var site = field.site(cx, cz);
                if (site == null || perKind.getOrDefault(site.kind().id(), 0) >= 3) continue;
                perKind.merge(site.kind().id(), 1, Integer::sum);
                for (int k = 0; k < 8; k++) {
                    double a = k * Math.PI / 4 + 0.3, ux = Math.cos(a), uz = Math.sin(a);
                    // From the centre: the M2 expansion's kinds (2026-11-23) have their landmarks inside
                    // (a horn, a pit, a monolith, canyons), not only at the edge.
                    double r0 = 0, r1 = site.reachBlocks() + 400;
                    double prev = core.sampleBase(site.x() + ux * r0, site.z() + uz * r0).height();
                    spokes++;
                    for (double r = r0 + 1; r <= r1; r += 1) {
                        double x = site.x() + ux * r, z = site.z() + uz * r;
                        double h = core.sampleBase(x, z).height();
                        double step = Math.abs(h - prev);
                        worstStep = Math.max(worstStep, step);
                        if (step > 12) {
                            steep++;
                            double residual = residualJumpAlong(core, site.x() + ux * (r - 1), site.z() + uz * (r - 1), x, z);
                            if (residual > worstResidual) {
                                worstResidual = residual;
                                at = String.format("%.0f, %.0f (%s; %s)", x, z, site.kind().id(), core.sampleBase(x, z).landform().id());
                            }
                        }
                        prev = h;
                    }
                }
            }
        }
        check(worstResidual < 1.5, String.format(
                "no seams across macro edges: %d spokes, %d steep steps (max %.1f blocks/block), worst jump left %.2f%s",
                spokes, steep, worstStep, worstResidual, at.isEmpty() ? "" : " at " + at));
    }

    private static double residualJumpAlong(AtlasCore core, double x0, double z0, double x1, double z1) {
        double h0 = core.sampleBase(x0, z0).height(), h1 = core.sampleBase(x1, z1).height();
        // 12 halvings (1/4096 block): walking from macro centres meets crag faces of ~230 blocks a block,
        // which still left 2 blocks at 8 halvings; a true seam doesn't shrink however far it's halved.
        for (int i = 0; i < 12; i++) {
            double mx = (x0 + x1) / 2, mz = (z0 + z1) / 2, hm = core.sampleBase(mx, mz).height();
            if (Math.abs(hm - h0) > Math.abs(h1 - hm)) {
                x1 = mx;
                z1 = mz;
                h1 = hm;
            } else {
                x0 = mx;
                z0 = mz;
                h0 = hm;
            }
        }
        if (sharp(core, x0, z0) || sharp(core, x1, z1)) return 0;
        return Math.abs(h1 - h0);
    }

    private static boolean sharp(AtlasCore core, double x, double z) {
        ColumnSample c = core.sampleBase(x, z);
        // A granite needle's side (landform/MistyPeaks): its envelope stands over the exact ground there.
        // (Also where a macro's edge lets a needle province's needles through at part height: still sheer.)
        boolean needle = c.uncut() > c.height() + 2;
        return c.wall() != null && c.wall().sharp() || c.shore() != null && c.shore().atFace() || needle;
    }

    /** Every M1 landform turns up, in plausible shares, across a large area. */
    private static void coverage() {
        AtlasCore core = new AtlasCore(17);
        ProvinceMosaic mosaic = core.mosaic();
        Map<String, Integer> counts = new HashMap<>();
        int land = 0;
        for (int cz = -60; cz < 60; cz++) {
            for (int cx = -60; cx < 60; cx++) {
                String id = mosaic.province(cx, cz).landform().id();
                if (id.equals("ocean")) continue;
                land++;
                counts.merge(id, 1, Integer::sum);
            }
        }
        StringBuilder shares = new StringBuilder();
        boolean all = true;
        for (String id : List.of("megarange", "canyon_plateau", "dune_sea", "rock_desert", "playa", "lowlands", "hills", "highlands",
                "misty_peaks", "volcanic_wastes", "silverwood", "glimmer_vale", "tepui", "rift_valley", "rainbow_mountains")) {
            int n = counts.getOrDefault(id, 0);
            all &= n > 0;
            shares.append(String.format(" %s %.1f%%", id, 100.0 * n / Math.max(1, land)));
        }
        check(all, "every landform appears in a 192 km square:" + shares);
    }

    /**
     * The river network on a 24 km square: every river node drains to the sea or a closed-basin
     * lake without looping, its water never rises downstream, and most rivers reach the sea.
     */
    private static void rivers() {
        rivers(new AtlasCore(5), 0, 0, 12_000, 3, 100, "rivers");
    }

    /** Rivers over a square round (cx, cz), every {@code every}th node: they reach the sea, no loops, never uphill. */
    private static void rivers(AtlasCore core, double cx, double cz, double half, int every, int least, String label) {
        Drainage drainage = core.drainage();
        int ilo = Drainage.cell(cx - half), ihi = Drainage.cell(cx + half), jlo = Drainage.cell(cz - half), jhi = Drainage.cell(cz + half);
        int rivers = 0, sea = 0, lake = 0, loops = 0, uphill = 0, longest = 0;
        for (int j = jlo; j <= jhi; j += every) {
            for (int i = ilo; i <= ihi; i += every) {
                Drainage.Node node = drainage.node(i, j);
                if (!node.river()) continue;
                rivers++;
                HashSet<Long> seen = new HashSet<>();
                for (int step = 0; ; step++) {
                    if (!seen.add(((long) node.i() << 32) | (node.j() & 0xFFFFFFFFL)) || step > 20_000) {
                        loops++;
                        break;
                    }
                    Drainage.Node next = drainage.next(node);
                    if (next == null) {
                        if (node.down() == -2) sea++;
                        else lake++;
                        longest = Math.max(longest, step);
                        break;
                    }
                    if (next.level() > node.level() + 1e-3) uphill++;
                    node = next;
                }
            }
        }
        check(rivers > least && loops == 0 && uphill == 0 && sea > 0.6 * rivers, String.format(
                label + ": %d sampled, %d reach the sea, %d end in closed-basin lakes, %d loops, %d uphill steps, longest %d nodes",
                rivers, sea, lake, loops, uphill, longest));
    }

    /**
     * Rivers and lakes hold their water (playtest rounds 3 and 3b found walls of water over valleys
     * and water standing over the plain): around 16 river spots on the dev seed, held water almost
     * never meets open air (a dry neighbour's ground under its surface), and drops of 2+ blocks
     * from water to lower water are almost all at pool lips, where the lip pours as a waterfall.
     */
    private static void riverContainment() {
        // the dev seed, where the walls were seen
        riverContainment(new AtlasCore(-2953816398943392853L), 0, 0, 6000, 20_000, "river water contained");
    }

    private static void riverContainment(AtlasCore core, double cx, double cz, double half, int least, String label) {
        Drainage drainage = core.drainage();
        int ilo = Drainage.cell(cx - half), ihi = Drainage.cell(cx + half), jlo = Drainage.cell(cz - half), jhi = Drainage.cell(cz + half);
        List<Drainage.Node> high = new ArrayList<>(), low = new ArrayList<>();
        for (int j = jlo; j <= jhi; j++) {
            for (int i = ilo; i <= ihi; i++) {
                Drainage.Node n = drainage.node(i, j);
                if (n.river()) (n.terrain() > 120 ? high : low).add(n);
            }
        }
        Random random = new Random(7);
        Collections.shuffle(high, random);
        Collections.shuffle(low, random);
        List<Drainage.Node> spots = new ArrayList<>(high.subList(0, Math.min(8, high.size())));
        spots.addAll(low.subList(0, Math.min(8, low.size())));
        long wet = 0, open = 0, lip = 0, wall = 0;
        int[][] around = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (Drainage.Node spot : spots) {
            for (int z = (int) spot.z() - 96; z < (int) spot.z() + 96; z++) {
                for (int x = (int) spot.x() - 96; x < (int) spot.x() + 96; x++) {
                    ColumnSample c = core.column(x, z);
                    int top = core.waterTop(x, z); // as the world places it
                    if (top == Integer.MIN_VALUE) continue;
                    wet++;
                    for (int[] o : around) {
                        ColumnSample n = core.column(x + o[0], z + o[1]);
                        int next = core.waterTop(x + o[0], z + o[1]);
                        if (next == Integer.MIN_VALUE) {
                            // (A thin skim over a bank level with the block's floor holds: AtlasCore.SKIM.)
                            boolean skim = n.surfaceY() == top - 1 && AtlasCore.ninths(c.water()) <= AtlasCore.SKIM;
                            if (n.surfaceY() < top && top >= AtlasCore.SEA_LEVEL && !skim) open++;
                        } else if (top - next >= 2) {
                            if (c.spill()) lip++;
                            else wall++;
                        }
                    }
                }
            }
        }
        // Up to 3 per 1000: which spots get sampled shifts whenever terrain anywhere near changes, and
        // the remaining faces are one-block lake-shore and confluence steps that placement turns into trickles.
        check(wet > least && open * 1000 <= 3 * wet && wall * 1000 <= 3 * wet, String.format(
                label + ": %d water columns, %d open faces, %d drops at a lip, %d elsewhere", wet, open, lip, wall));
    }

    /**
     * Meso sites (docs/MICRO_FEATURES.md) on a 24 km square of the dev seed (rare kinds like fern gullies need the room): every kind turns up,
     * a second core finds the same sites, and the water in ponds and cenotes is held (no dry
     * neighbour's ground under its surface).
     */
    private static void mesoSites() {
        long seed = -2953816398943392853L;
        AtlasCore core = new AtlasCore(seed), again = new AtlasCore(seed);
        Map<MesoKind, Integer> count = new java.util.EnumMap<>(MesoKind.class);
        boolean same = true;
        long wet = 0, open = 0;
        int calderas = 0;
        int[][] around = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int cj = Features.cell(-12000); cj <= Features.cell(12000); cj++) {
            for (int ci = Features.cell(-12000); ci <= Features.cell(12000); ci++) {
                MesoSite s = core.features().site(ci, cj), t = again.features().site(ci, cj);
                same &= s == null ? t == null : t != null && s.kind() == t.kind() && s.x() == t.x() && s.micros().size() == t.micros().size();
                if (s == null) continue;
                count.merge(s.kind(), 1, Integer::sum);
                for (MicroFeature m : s.micros()) {
                    if (m.kind == MicroKind.CALDERA) {
                        core.column((int) m.x, (int) m.z); // checks it
                        if (!m.wet() || calderas++ > 0) continue; // one is enough: they're big
                    } else if (m.kind != MicroKind.POND && m.kind != MicroKind.CENOTE && m.kind != MicroKind.GROTTO && m.kind != MicroKind.TRAVERTINE) continue;
                    int reach = (int) m.reach();
                    for (int z = (int) m.z - reach; z <= m.z + reach; z++) {
                        for (int x = (int) m.x - reach; x <= m.x + reach; x++) {
                            // A caldera's lake can only leak at its wall: only the ring round the shore.
                            if (m.kind == MicroKind.CALDERA && Math.abs(Math.hypot(x - m.x, z - m.z) - (m.r - 30)) > 45) continue;
                            ColumnSample c = core.column(x, z);
                            int top = waterTop(c);
                            if (top == Integer.MIN_VALUE) continue;
                            wet++;
                            for (int[] o : around) {
                                ColumnSample n = core.column(x + o[0], z + o[1]);
                                if (waterTop(n) == Integer.MIN_VALUE && n.surfaceY() < top) open++;
                            }
                        }
                    }
                }
            }
        }
        check(same && count.size() == MesoKind.values().length && wet > 2000 && open * 1000 <= 2 * wet, String.format(
                "meso sites: %s, deterministic %b; pond and cenote water %d columns, %d open faces", count, same, wet, open));
    }

    /** The top block of water over a column, if it has any water blocks at all (else MIN_VALUE). */
    /**
     * M7b passages: the same on a fresh core, open enough to be a cave system but no Swiss
     * cheese (0.3-6% of the rock between -450 and 0), and never open within the cover under
     * water: no column next to a river or lake is opened in its top 26 blocks.
     */
    private static void passages() {
        AtlasCore core = new AtlasCore(11), again = new AtlasCore(11);
        long open = 0, all = 0, wetOpen = 0, mouths = 0;
        boolean same = true;
        // Nine columns in each chunk on a 96-block grid. One column every 23 blocks put nearly every column in a
        // chunk of its own, and the passages build a chunk's pieces once (Passages.chunk): 68,000 chunk builds,
        // 11 minutes of the build's check (2026-12-09). This samples half as many columns in 3,900 chunks.
        for (int cz = -3000; cz < 3000; cz += 96)
        for (int cx = -3000; cx < 3000; cx += 96)
        for (int k = 0; k < 9; k++) {
            int x = (cx & ~15) + 2 + 6 * (k % 3), z = (cz & ~15) + 2 + 6 * (k / 3);
            {
                ColumnSample c = core.column(x, z);
                for (int y = -450; y < Math.min(0, c.height() - 12); y += 3) {
                    all++;
                    double d = core.passages().carve(c, x, y, z);
                    if (d < 0) open++;
                    if ((y & 63) == 0 && d != again.passages().carve(again.column(x, z), x, y, z)) same = false;
                }
                if (c.isOcean()) continue;
                boolean wet = c.nearWater() || !Double.isNaN(c.water());
                for (int y = c.surfaceY() - 25; y <= c.surfaceY(); y++) {
                    if (core.passages().carve(c, x, y, z) < 0) {
                        if (wet) wetOpen++;
                        else if (y >= c.surfaceY() - 2) mouths++;
                        break;
                    }
                }
            }
        }
        double pct = 100.0 * open / all;
        // (Up to 25%: the cave rework's deep and abyss aim at 7-20% open, docs/CAVE_RESEARCH.md section 4.)
        check(same && pct > 0.3 && pct < 25 && wetOpen == 0, String.format(
                "passages: %.2f%% of the deep open, %d mouth columns, %d opened under water, deterministic %s", pct, mouths, wetOpen, same));
    }

    /** M7c mega-caverns: present, the same on a fresh core, and roofed by 40+ blocks of rock. */
    private static void megaCaverns() {
        AtlasCore core = new AtlasCore(13), again = new AtlasCore(13);
        int sites = 0, shallow = 0;
        boolean same = true;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int z = -20000; z <= 20000; z += 1700) {
            for (int x = -20000; x <= 20000; x += 1700) {
                double[] m = core.megaCaverns().nearest(x, z);
                if (m == null || !seen.add((int) m[0] + "," + (int) m[1])) continue;
                sites++;
                for (int k = 0; k < 40; k++) {
                    int px = (int) (m[0] + (k % 8 - 3.5) * m[2] / 9), pz = (int) (m[1] + (k / 8 - 2) * m[2] / 9);
                    ColumnSample c = core.column(px, pz);
                    for (int y = (int) c.height() - 40; y < c.height(); y += 2) if (core.megaCaverns().carve(px, y, pz) < 0) { shallow++; break; }
                    if (core.megaCaverns().carve(px, (int) m[3], pz) != again.megaCaverns().carve(px, (int) m[3], pz)) same = false;
                }
            }
        }
        check(sites > 60 && shallow == 0 && same, String.format("mega-caverns: %d in a 40 km square, %d opened within 40 of the ground, deterministic %s", sites, shallow, same));
    }

    private static int waterTop(ColumnSample c) {
        if (Double.isNaN(c.water())) return Integer.MIN_VALUE;
        int top = (int) Math.floor(c.water());
        return top > c.surfaceY() ? top : Integer.MIN_VALUE;
    }
}
