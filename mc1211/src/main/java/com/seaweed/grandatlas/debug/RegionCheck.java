package com.seaweed.grandatlas.debug;

import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.api.FloorRegions;
import com.seaweed.grandatlas.api.GrandAtlasFloors;
import com.seaweed.grandatlas.api.GrandAtlasRegions;
import com.seaweed.grandatlas.api.RegionInfo;
import com.seaweed.grandatlas.api.RegionSocket;
import com.seaweed.grandatlas.core.preview.RegionPng;
import com.seaweed.grandatlas.core.region.Region;
import com.seaweed.grandatlas.core.region.RegionMap;
import com.seaweed.grandatlas.core.region.RegionWorld;
import com.seaweed.grandatlas.world.region.Regions;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * The regionCheck dev run (docs/REGIONS.md). On the test floor ({@code grandatlas:test_floor}): the map as the
 * server built it, the same map from a second build, every guarantee placed, nothing on the pad or past
 * the lip, every child inside its parent, the API against the map, sockets on the planned ground. On the
 * overworld, as an endless world with the test region types: areas the same in either build order, every
 * region inside its area, the API's chain and nearest. Writes {@code run-floor/grandatlas/region_check.txt},
 * {@code region_map.png} and {@code region_map_endless.png}, then stops. No chunks are generated.
 */
public final class RegionCheck {
    private RegionCheck() {}

    private static final ResourceKey<Level> TEST_FLOOR =
            ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "test_floor"));

    public static void run(MinecraftServer server) {
        StringBuilder out = new StringBuilder();
        ServerLevel level = server.getLevel(TEST_FLOOR);
        if (level == null) {
            write(server, "regionCheck: no grandatlas:test_floor in this build (a -Prelease build leaves it out)\n");
            return;
        }
        floor(server, level, out);
        endless(server, out);
        write(server, out.toString());
    }

    private static void floor(MinecraftServer server, ServerLevel level, StringBuilder out) {
        Regions.Built built = Regions.of(level);
        if (built == null) {
            out.append("floor: the test floor has no regions\n");
            return;
        }
        RegionMap map = built.world().whole();
        out.append(String.format("floor: %d regions, %d sockets, %d region types loaded%n", map.regions().size(), map.sockets().size(), built.types().size()));
        Regions.Built again = Regions.rebuild(level, null);
        out.append(String.format("same map from a second build: %s (digest %016x)%n", again != null && again.world().whole().digest() == map.digest(), map.digest()));
        Map<String, Integer> counts = new TreeMap<>();
        for (Region r : map.regions()) counts.merge(r.def().id(), 1, Integer::sum);
        out.append("regions by type: ").append(counts).append('\n');
        var cfg = GrandAtlasFloors.config(level).flatMap(c -> c.regions()).orElse(null);
        if (cfg != null) {
            for (var g : cfg.guaranteed()) {
                int have = 0;
                for (Region r : map.regions()) if (r.depth() == 0 && r.def().id().equals(g.region().toString())) have++;
                out.append(String.format("guaranteed %s: %d of %d%n", g.region(), have, g.count()));
            }
        }
        for (String note : map.notes()) out.append("note: ").append(note).append('\n');
        var floor = built.core().floor();
        int pastLip = 0, onPad = 0, outsideParent = 0;
        for (Region r : map.regions()) {
            double c = Math.cos(r.angle()), s = Math.sin(r.angle());
            for (int k = 0; k < 32; k++) {
                double t = k * Math.PI / 16, lu = Math.cos(t) * r.a(), lv = Math.sin(t) * r.b();
                double px = r.x() + lu * c - lv * s, pz = r.z() + lu * s + lv * c;
                if (floor.edge(px, pz) < floor.reach()) pastLip++;
                if (r.def().onPad() < 0 && r.parent() < 0) for (var p : floor.pads()) if (Math.hypot(px - p.x(), pz - p.z()) < p.radius() + p.blend()) onPad++;
                if (r.parent() >= 0 && map.get(r.parent()).inside(px, pz) > 1) outsideParent++;
            }
        }
        out.append(String.format("edge points past the lip %d, on the pad %d, outside the parent %d (want 0, 0, 0)%n", pastLip, onPad, outsideParent));
        apiAgainstMap(level, built, out, 0, 0, 2000);
        int badY = 0;
        for (RegionSocket s : GrandAtlasRegions.sockets(level, null)) {
            int ground = GrandAtlasFloors.surfaceHeight(level, s.pos().getX(), s.pos().getZ()).orElse(Integer.MIN_VALUE);
            if (s.pos().getY() != ground + 1) badY++;
            if (GrandAtlasRegions.chainAt(level, s.pos().getX(), s.pos().getY(), s.pos().getZ()).stream().noneMatch(r -> r.id() == s.region())) badY += 1000;
        }
        out.append(String.format("sockets: %d, off the planned ground or outside their region: %d%n", GrandAtlasRegions.sockets(level, null).size(), badY));
        for (RegionSocket s : GrandAtlasRegions.sockets(level, "dungeon_entrance")) {
            StringBuilder chain = new StringBuilder();
            for (RegionInfo r : GrandAtlasRegions.chainAt(level, s.pos().getX(), s.pos().getY(), s.pos().getZ())) chain.append(r.type().getPath()).append(" < ");
            out.append(String.format("dungeon_entrance at %d %d %d, chain: %s%n", s.pos().getX(), s.pos().getY(), s.pos().getZ(), chain));
        }
        try {
            Path png = server.getServerDirectory().resolve("grandatlas").resolve("region_map.png");
            RegionPng.write(built.core(), map, png.toFile());
            out.append("floor picture: ").append(png.toAbsolutePath()).append('\n');
        } catch (Exception e) {
            out.append("floor picture failed: ").append(e).append('\n');
        }
    }

    /** The overworld as an endless world with the test region types (it has no regions block of its own yet). */
    private static void endless(MinecraftServer server, StringBuilder out) {
        ServerLevel level = server.overworld();
        out.append("overworld's own regions: ").append(Regions.of(level) == null ? "none" : "on").append('\n');
        FloorRegions test = FloorRegions.of(
                List.of(new FloorRegions.Count(ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "test_canyon"), 1),
                        new FloorRegions.Count(ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "test_mine"), 2)),
                List.of(new FloorRegions.Weighted(ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "test_grove_hollow"), 3),
                        new FloorRegions.Weighted(ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "test_ruin_field"), 2)));
        Regions.Built a = Regions.rebuild(level, test), b = Regions.rebuild(level, test);
        if (a == null || b == null) {
            out.append("endless: could not build the overworld's test regions\n");
            return;
        }
        int[][] order = {{0, 0}, {1, 0}, {0, 1}, {1, 1}, {-1, 0}, {-1, -1}, {2, -1}};
        long t0 = System.nanoTime();
        long[] d = new long[order.length];
        for (int k = 0; k < order.length; k++) d[k] = a.world().area(order[k][0], order[k][1]).digest();
        double msArea = (System.nanoTime() - t0) / 1e6 / order.length;
        boolean same = true;
        for (int k = order.length - 1; k >= 0; k--) same &= b.world().area(order[k][0], order[k][1]).digest() == d[k];
        int regions = 0, outside = 0, A = RegionWorld.AREA, M = RegionWorld.MARGIN;
        List<RegionMap> maps = new ArrayList<>();
        for (int[] o : order) {
            RegionMap m = a.world().area(o[0], o[1]);
            maps.add(m);
            for (Region r : m.regions()) {
                regions++;
                double c = Math.cos(r.angle()), s = Math.sin(r.angle());
                for (int k = 0; k < 16; k++) {
                    double t = k * Math.PI / 8, px = r.x() + Math.cos(t) * r.a() * c - Math.sin(t) * r.b() * s, pz = r.z() + Math.cos(t) * r.a() * s + Math.sin(t) * r.b() * c;
                    if (px < o[0] * A + M - 1 || pz < o[1] * A + M - 1 || px > (o[0] + 1) * A - M + 1 || pz > (o[1] + 1) * A - M + 1) outside++;
                }
            }
        }
        out.append(String.format("endless: %d areas, %d regions, %.0f ms an area; same maps in either build order %s; edge points outside their area %d (want 0)%n",
                order.length, regions, msArea, same, outside));
        // The API's chain at random points against the area maps (through the same world as the API would use).
        int points = 0, inRegion = 0, mismatched = 0;
        SplittableRandom rnd = new SplittableRandom(3);
        for (int i = 0; i < 20000; i++) {
            int x = rnd.nextInt(-A, 2 * A), z = rnd.nextInt(-A, 2 * A);
            List<Region> want = a.world().chainAt(x + 0.5, z + 0.5), got = b.world().chainAt(x + 0.5, z + 0.5);
            points++;
            if (!want.isEmpty()) inRegion++;
            if (want.size() != got.size()) mismatched++;
            else for (int k = 0; k < want.size(); k++) if (want.get(k).index() != got.get(k).index() || !want.get(k).def().id().equals(got.get(k).def().id())) mismatched++;
        }
        out.append(String.format("endless chainAt at %d random points: %d in a region, %d mismatched between two worlds%n", points, inRegion, mismatched));
        var near = a.world().nearest("grandatlas:test_canyon", 0.5, 0.5, 8192);
        out.append("endless nearest test_canyon to 0 0: ").append(near == null ? "none" : String.format("%.0f %.0f, id %d", near.region().x(), near.region().z(), near.id())).append('\n');
        if (near != null) {
            var back = a.world().byId(near.id());
            out.append("  its id finds it again: ").append(back != null && back.region().x() == near.region().x()).append('\n');
        }
        try {
            Path png = server.getServerDirectory().resolve("grandatlas").resolve("region_map_endless.png");
            RegionPng.writeArea(a.core(), maps, 512, 0, 1600, png.toFile());
            out.append("endless picture: ").append(png.toAbsolutePath()).append('\n');
        } catch (Exception e) {
            out.append("endless picture failed: ").append(e).append('\n');
        }
    }

    private static void apiAgainstMap(ServerLevel level, Regions.Built built, StringBuilder out, int cx, int cz, int r) {
        SplittableRandom rnd = new SplittableRandom(7);
        int points = 0, inRegion = 0, mismatched = 0;
        long q0 = System.nanoTime();
        for (int i = 0; i < 20000; i++) {
            int x = cx + rnd.nextInt(-r, r), z = cz + rnd.nextInt(-r, r);
            List<RegionInfo> chain = GrandAtlasRegions.chainAt(level, x, 64, z);
            RegionMap m = built.world().mapAt(x + 0.5, z + 0.5);
            List<Region> want = m.chainAt(x + 0.5, z + 0.5);
            points++;
            if (!chain.isEmpty()) inRegion++;
            if (chain.size() != want.size()) mismatched++;
            else for (int k = 0; k < chain.size(); k++) if (chain.get(k).id() != m.id(want.get(k).index())) mismatched++;
        }
        out.append(String.format("api chainAt at %d random points: %d in a region, %d mismatched against the map, %.2f us a call%n", points, inRegion, mismatched,
                (System.nanoTime() - q0) / 1000.0 / points));
    }

    private static void write(MinecraftServer server, String report) {
        GrandAtlas.LOG.info("[region check]\n{}", report);
        try {
            Path out = server.getServerDirectory().resolve("grandatlas").resolve("region_check.txt");
            Files.createDirectories(out.getParent());
            Files.writeString(out, report);
        } catch (Exception e) {
            GrandAtlas.LOG.error("[region check] write failed", e);
        }
    }
}
