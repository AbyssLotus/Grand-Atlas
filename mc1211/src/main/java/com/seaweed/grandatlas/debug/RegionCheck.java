package com.seaweed.grandatlas.debug;

import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.api.GrandAtlasFloors;
import com.seaweed.grandatlas.api.GrandAtlasRegions;
import com.seaweed.grandatlas.api.RegionInfo;
import com.seaweed.grandatlas.api.RegionSocket;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.preview.RegionPng;
import com.seaweed.grandatlas.core.region.Region;
import com.seaweed.grandatlas.core.region.RegionMap;
import com.seaweed.grandatlas.world.CoreHandle;
import com.seaweed.grandatlas.world.region.Regions;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * The regionCheck dev run (docs/REGIONS_PLAN.md, phase R1): on the test floor ({@code grandatlas:test_floor},
 * whose config carries a {@code regions} block and whose types are {@code data/grandatlas/grandatlas/region/test_*.json}),
 * builds the region map as the server does, then checks it: the same map from a second build, every
 * guarantee placed, nothing on the pad or past the lip, every child inside its parent, the API's
 * chain at random points against the map's, sockets on the planned ground. Writes
 * {@code run-floor/grandatlas/region_check.txt} and {@code region_map.png}, then stops. No chunks are generated.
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
        long t0 = System.nanoTime();
        Regions.Built built = Regions.of(level);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        RegionMap map = built.map();
        AtlasCore core = CoreHandle.coreOf(level);
        out.append(String.format("regionCheck: %d regions, %d sockets, %d region types loaded, map %s ms (built at server start if 0)%n",
                map.regions().size(), map.sockets().size(), built.types().size(), ms));

        // ---- determinism (acceptance 1)
        RegionMap again = Regions.rebuild(level).map();
        out.append(String.format("same map from a second build: %s (digest %016x)%n", again.digest() == map.digest(), map.digest()));

        // ---- guarantees (acceptance 2)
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

        // ---- clearance (acceptance 3)
        var floor = core.floor();
        int pastLip = 0, onPad = 0, outsideParent = 0;
        for (Region r : map.regions()) {
            double c = Math.cos(r.angle()), s = Math.sin(r.angle());
            for (int k = 0; k < 32; k++) {
                double t = k * Math.PI / 16, lu = Math.cos(t) * r.a(), lv = Math.sin(t) * r.b();
                double px = r.x() + lu * c - lv * s, pz = r.z() + lu * s + lv * c;
                if (floor.edge(px, pz) < floor.reach()) pastLip++;
                if (r.def().onPad() < 0 && r.parent() < 0) {
                    for (var p : floor.pads()) if (Math.hypot(px - p.x(), pz - p.z()) < p.radius() + p.blend()) onPad++;
                }
                if (r.parent() >= 0 && map.get(r.parent()).inside(px, pz) > 1) outsideParent++;
            }
        }
        out.append(String.format("edge points past the lip %d, on the pad %d, outside the parent %d (want 0, 0, 0)%n", pastLip, onPad, outsideParent));

        // ---- the API against the map (acceptance 7's half that is Grand Atlas's)
        SplittableRandom rnd = new SplittableRandom(7);
        int points = 0, inRegion = 0, mismatched = 0;
        long q0 = System.nanoTime();
        for (int i = 0; i < 20000; i++) {
            int x = rnd.nextInt(-2000, 2000), z = rnd.nextInt(-2000, 2000);
            List<RegionInfo> chain = GrandAtlasRegions.chainAt(level, x, 64, z);
            List<Region> want = map.chainAt(x + 0.5, z + 0.5);
            points++;
            if (!chain.isEmpty()) inRegion++;
            if (chain.size() != want.size()) mismatched++;
            else for (int k = 0; k < chain.size(); k++) if (chain.get(k).index() != want.get(k).index()) mismatched++;
        }
        double us = (System.nanoTime() - q0) / 1000.0 / points;
        out.append(String.format("api chainAt at %d random points: %d in a region, %d mismatched against the map, %.2f us a call%n", points, inRegion, mismatched, us));
        int badY = 0;
        for (RegionSocket s : GrandAtlasRegions.sockets(level)) {
            int ground = GrandAtlasFloors.surfaceHeight(level, s.pos().getX(), s.pos().getZ()).orElse(Integer.MIN_VALUE);
            if (s.pos().getY() != ground + 1) badY++;
            RegionInfo owner = GrandAtlasRegions.get(level, s.region()).orElse(null);
            boolean inside = owner != null && GrandAtlasRegions.chainAt(level, s.pos().getX(), s.pos().getY(), s.pos().getZ()).stream().anyMatch(r -> r.index() == owner.index());
            if (!inside) badY += 1000;
        }
        out.append(String.format("sockets: %d, off the planned ground or outside their region: %d%n", GrandAtlasRegions.sockets(level).size(), badY));
        for (RegionSocket s : GrandAtlasRegions.sockets(level, "dungeon_entrance")) {
            StringBuilder chain = new StringBuilder();
            for (RegionInfo r : GrandAtlasRegions.chainAt(level, s.pos().getX(), s.pos().getY(), s.pos().getZ())) chain.append(r.type().getPath()).append(" < ");
            out.append(String.format("dungeon_entrance at %d %d %d, chain: %s%n", s.pos().getX(), s.pos().getY(), s.pos().getZ(), chain));
        }
        GrandAtlasRegions.nearest(level, ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "test_canyon"), net.minecraft.core.BlockPos.ZERO)
                .ifPresent(r -> out.append(String.format("nearest test_canyon to 0 0: #%d at %.0f %.0f%n", r.index(), r.centerX(), r.centerZ())));
        out.append("overworld (no regions): hasRegions = ").append(GrandAtlasRegions.hasRegions(server.overworld())).append('\n');
        try {
            Path png = server.getServerDirectory().resolve("grandatlas").resolve("region_map.png");
            RegionPng.write(core, map, png.toFile());
            out.append("map picture: ").append(png.toAbsolutePath()).append('\n');
        } catch (Exception e) {
            out.append("map picture failed: ").append(e).append('\n');
        }
        write(server, out.toString());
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
