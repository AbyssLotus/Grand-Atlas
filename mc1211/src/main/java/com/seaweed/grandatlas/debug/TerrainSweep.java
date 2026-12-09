package com.seaweed.grandatlas.debug;

import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.ColumnSample;
import com.seaweed.grandatlas.world.AtlasAssets;
import com.seaweed.grandatlas.world.CoreHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * The dev "terrainSweep" run (system property grandatlas.terrainSweep): looks for generation faults in
 * real generated blocks, where the core's height field can't show them, then stops.
 * <ul>
 * <li>Windows of chunks across the map are generated to FEATURES (no fluid ticks yet) and their inner
 * chunks read: sheer walls and one-column spikes and pits in the real ground, terrain floating free of
 * the ground, water and lava with open air under or beside them (it would pour out), trees standing on
 * nothing, and trees buried under the ground (something built over them).</li>
 * <li>Grand Atlas's big assets (rock formations, god trees) over a wide square, judged from the core:
 * pairs whose footprints overlap, footprints reaching into water (built, they are sliced off there in a
 * vertical cut), into meso sites, set pieces, plateau walls and carved ground, and assets overlapping the
 * structures in the generated windows.</li>
 * </ul>
 * Writes grandatlas/terrain_sweep.txt and terrain_sweep.tsv (one row per finding) under the game folder.
 */
public final class TerrainSweep {
    private TerrainSweep() {}

    /** Inner square of a window that is read (its ring of chunks only feeds features into it). */
    private static final int WIN = 7;

    private record Hit(String kind, int x, int y, int z, double size, String where) {}

    public static void run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        AtlasCore core = CoreHandle.coreOf(level);
        if (core == null) {
            GrandAtlas.LOG.error("[terrain sweep] no Grand Atlas core on the overworld");
            return;
        }
        List<Hit> hits = new ArrayList<>();
        StringBuilder log = new StringBuilder();
        long t0 = System.nanoTime();

        // 1. Asset overlaps over a wide square, from the core alone.
        int span = Integer.getInteger("grandatlas.sweepAssets", 12000);
        List<AtlasAssets.Placed> placed = AtlasAssets.placedIn(core, -span, -span, span, span, false);
        assetChecks(core, placed, hits, log);
        log.append(String.format("assets: %d judged in +-%d (%.0f s)%n", placed.size(), span, (System.nanoTime() - t0) / 1e9));

        // 2. Windows of real blocks.
        List<int[]> centres = new ArrayList<>();
        int grid = Integer.getInteger("grandatlas.sweepGrid", 8), step = Integer.getInteger("grandatlas.sweepStep", 3500);
        for (int j = 0; j < grid; j++)
            for (int i = 0; i < grid; i++)
                centres.add(new int[] {(int) ((i - (grid - 1) / 2.0) * step), (int) ((j - (grid - 1) / 2.0) * step)});
        String extra = System.getProperty("grandatlas.sweepAt", "");
        for (String p : extra.split("/")) { // "x:z/x:z" (no spaces or semicolons: it passes through cmd)
            String[] xz = p.trim().split(":");
            if (xz.length == 2) centres.add(new int[] {Integer.parseInt(xz[0]), Integer.parseInt(xz[1])});
        }
        Map<String, int[]> heightCheck = new TreeMap<>();
        int windows = 0, columns = 0;
        ServerChunkCache cache = level.getChunkSource();
        for (int[] c : centres) {
            int cx0 = Math.floorDiv(c[0], 16) - WIN / 2, cz0 = Math.floorDiv(c[1], 16) - WIN / 2;
            List<CompletableFuture<ChunkResult<ChunkAccess>>> futures = new ArrayList<>();
            for (int dz = 0; dz < WIN; dz++)
                for (int dx = 0; dx < WIN; dx++)
                    futures.add(cache.getChunkFuture(cx0 + dx, cz0 + dz, ChunkStatus.FEATURES, true));
            server.managedBlock(() -> futures.stream().allMatch(CompletableFuture::isDone));
            ChunkAccess[] chunks = new ChunkAccess[WIN * WIN];
            boolean ok = true;
            for (int k = 0; k < chunks.length; k++) {
                chunks[k] = futures.get(k).join().orElse(null);
                if (chunks[k] == null) ok = false;
            }
            if (!ok) {
                log.append("window at ").append(c[0]).append(' ').append(c[1]).append(" failed to generate\n");
                continue;
            }
            columns += window(core, chunks, cx0 * 16, cz0 * 16, hits, heightCheck, placed);
            windows++;
            // Let the server unload what it can between windows.
            if (windows % 8 == 0) GrandAtlas.LOG.info("[terrain sweep] {} of {} windows", windows, centres.size());
        }
        log.append(String.format("windows: %d of %d chunks each (inner %d read), %d columns, %.0f s in all%n",
                windows, WIN * WIN, (WIN - 2) * (WIN - 2), columns, (System.nanoTime() - t0) / 1e9));
        int[] hc = heightCheck.getOrDefault("all", new int[2]);
        log.append(String.format("real ground against the core's height: %d of %d columns within 3 blocks%n", hc[0], hc[1]));

        // Report: counts per kind and place, worst first.
        Map<String, List<Hit>> byKind = new TreeMap<>();
        for (Hit h : hits) byKind.computeIfAbsent(h.kind, k -> new ArrayList<>()).add(h);
        StringBuilder out = new StringBuilder("Terrain sweep\n").append(log);
        for (var e : byKind.entrySet()) {
            List<Hit> l = e.getValue();
            out.append(String.format("%n== %s: %d%n", e.getKey(), l.size()));
            Map<String, List<Hit>> byWhere = new HashMap<>();
            for (Hit h : l) byWhere.computeIfAbsent(h.where, k -> new ArrayList<>()).add(h);
            byWhere.entrySet().stream().sorted((p, q) -> q.getValue().size() - p.getValue().size()).limit(30).forEach(w -> {
                List<Hit> hl = w.getValue();
                hl.sort((p, q) -> Double.compare(q.size, p.size));
                Hit b = hl.get(0);
                out.append(String.format("%6d  max %6.1f  %s   e.g. %d %d %d%n", hl.size(), b.size, w.getKey(), b.x, b.y, b.z));
            });
        }
        StringBuilder tsv = new StringBuilder();
        for (Hit h : hits) tsv.append(String.format("%s\t%d\t%d\t%d\t%.1f\t%s%n", h.kind, h.x, h.y, h.z, h.size, h.where));
        try {
            Path dir = server.getServerDirectory().resolve("grandatlas");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("terrain_sweep.txt"), out);
            Files.writeString(dir.resolve("terrain_sweep.tsv"), tsv);
        } catch (Exception ex) {
            GrandAtlas.LOG.error("[terrain sweep] write failed", ex);
        }
        GrandAtlas.LOG.info("[terrain sweep] done: {} findings", hits.size());
    }

    private static String tag(ColumnSample c) {
        StringBuilder s = new StringBuilder();
        if (c.macro() != null) s.append(c.macro().getClass().getSimpleName()).append('/').append(c.macroZone()).append(" | ");
        s.append(c.landform().getClass().getSimpleName()).append('/').append(c.zone());
        if (c.site() != null) s.append(" | site:").append(c.site().kind().id());
        if (c.micro() != null && c.micro().present()) s.append(" | micro:").append(c.micro().kind.id());
        if (c.wall() != null) s.append(" | wall");
        if (c.sculpt() != null) s.append(" | sculpt");
        if (c.shore() != null) s.append(" | shore");
        if (!Double.isNaN(c.water())) s.append(" | water");
        if (c.rock() > 0) s.append(" | rock");
        return s.toString();
    }

    // ---------------------------------------------------------------- assets

    private static void assetChecks(AtlasCore core, List<AtlasAssets.Placed> placed, List<Hit> hits, StringBuilder log) {
        // Pairs: a grid of buckets 256 wide so each asset meets only its neighbours.
        Map<Long, List<AtlasAssets.Placed>> bucket = new HashMap<>();
        for (AtlasAssets.Placed p : placed) bucket.computeIfAbsent(key(p.x() >> 8, p.z() >> 8), k -> new ArrayList<>()).add(p);
        Map<String, Integer> layerCount = new TreeMap<>();
        for (AtlasAssets.Placed p : placed) layerCount.merge(p.layer(), 1, Integer::sum);
        log.append("assets by layer: ").append(layerCount).append('\n');
        for (AtlasAssets.Placed a : placed) {
            int bi = a.x() >> 8, bj = a.z() >> 8;
            for (int dj = -1; dj <= 1; dj++)
                for (int di = -1; di <= 1; di++)
                    for (AtlasAssets.Placed b : bucket.getOrDefault(key(bi + di, bj + dj), List.of())) {
                        if (b == a || (b.x() < a.x() || b.x() == a.x() && b.z() <= a.z())) continue; // each pair once
                        double d = Math.hypot(a.x() - b.x(), a.z() - b.z());
                        // Reach is half the longer side: footprints overlap well before the circles do, so
                        // judge by 0.7 of each reach (the asset's body, not its corners).
                        double meet = 0.7 * (a.reach() + b.reach());
                        if (d < meet) hits.add(new Hit("asset-overlap", a.x(), a.ground(), a.z(), meet - d,
                                a.layer() + " x " + b.layer() + (a.layer().equals(b.layer()) ? " (same layer)" : "")));
                    }
            // Footprint: what the ground under the asset's body is.
            int r = a.reach();
            int wet = 0, site = 0, wall = 0, sculpt = 0, samples = 0;
            for (int k = 0; k < 16; k++) {
                double ang = k * Math.PI / 8;
                for (double f = 0.35; f <= 0.71; f += 0.35) {
                    int x = a.x() + (int) Math.round(Math.cos(ang) * r * f), z = a.z() + (int) Math.round(Math.sin(ang) * r * f);
                    ColumnSample c = core.column(x, z);
                    samples++;
                    if (!Double.isNaN(c.water()) || c.nearWater()) wet++;
                    if (c.site() != null || c.micro() != null && c.micro().present()) site++;
                    if (c.wall() != null) wall++;
                    if (c.sculpt() != null) sculpt++;
                }
            }
            String what = a.layer() + " " + a.asset();
            if (wet > 0) hits.add(new Hit("asset-into-water (sliced at the bank)", a.x(), a.ground(), a.z(), wet, a.layer()));
            if (site > 0) hits.add(new Hit("asset-into-meso-site", a.x(), a.ground(), a.z(), site, a.layer()));
            if (wall > 0) hits.add(new Hit("asset-onto-plateau-wall", a.x(), a.ground(), a.z(), wall, a.layer()));
            if (sculpt > 0) hits.add(new Hit("asset-over-sculpt", a.x(), a.ground(), a.z(), sculpt, a.layer()));
            if (core.setPieces().crowds(a.x(), a.z(), 0.7 * r)) hits.add(new Hit("asset-into-set-piece", a.x(), a.ground(), a.z(), r, a.layer()));
        }
    }

    private static long key(int i, int j) {
        return ((long) i << 32) ^ (j & 0xFFFFFFFFL);
    }

    // ---------------------------------------------------------------- blocks

    private static boolean terrain(BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && s.blocksMotion() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS)
                && !s.is(Blocks.MUSHROOM_STEM) && !s.is(Blocks.RED_MUSHROOM_BLOCK) && !s.is(Blocks.BROWN_MUSHROOM_BLOCK) && !s.is(Blocks.BAMBOO);
    }

    private static boolean open(BlockState s) {
        return s.isAir();
    }

    /** Reads one window; returns the columns read. */
    private static int window(AtlasCore core, ChunkAccess[] chunks, int bx0, int bz0, List<Hit> hits, Map<String, int[]> heightCheck,
            List<AtlasAssets.Placed> placed) {
        final int W = WIN * 16, lo = 16, hi = W - 16; // the inner chunks
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int minY = chunks[0].getMinBuildHeight();
        // Ground: the top terrain block (not leaves, logs or plants) in every column of the window.
        int[] ground = new int[W * W], top = new int[W * W];
        int gMin = Integer.MAX_VALUE, tMax = Integer.MIN_VALUE;
        for (int z = 0; z < W; z++) {
            for (int x = 0; x < W; x++) {
                ChunkAccess c = chunks[(z >> 4) * WIN + (x >> 4)];
                int t = c.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15);
                top[z * W + x] = t;
                int y = t;
                while (y > minY && !terrain(c.getBlockState(p.set(bx0 + x, y, bz0 + z)))) y--;
                ground[z * W + x] = y;
                if (x >= lo - 1 && x <= hi && z >= lo - 1 && z <= hi) {
                    gMin = Math.min(gMin, y);
                    tMax = Math.max(tMax, t);
                }
            }
        }
        int[] all = heightCheck.computeIfAbsent("all", k -> new int[2]);
        // Height field of the real ground.
        for (int z = lo; z < hi; z++) {
            for (int x = lo; x < hi; x++) {
                int g = ground[z * W + x];
                int wx = bx0 + x, wz = bz0 + z;
                int e = ground[z * W + x + 1], w = ground[z * W + x - 1], n = ground[(z - 1) * W + x], s = ground[(z + 1) * W + x];
                int mx = Math.max(Math.max(e, w), Math.max(n, s)), mn = Math.min(Math.min(e, w), Math.min(n, s));
                if ((x & 3) == 0 && (z & 3) == 0) {
                    all[1]++;
                    if (Math.abs(core.column(wx, wz).height() - (g + 1)) <= 3) all[0]++;
                }
                if (g - mx >= 5) hits.add(new Hit("spike (one column)", wx, g, wz, g - mx, tag(core.column(wx, wz))));
                if (mn - g >= 5) hits.add(new Hit("pit (one column)", wx, g, wz, mn - g, tag(core.column(wx, wz))));
                // Sheer: only from the high side, east and south, so each wall step is counted once.
                for (int q = 0; q < 2; q++) {
                    int o = q == 0 ? e : s;
                    int d = g - o;
                    if (Math.abs(d) >= 12) {
                        int hx = d > 0 ? wx : wx + (q == 0 ? 1 : 0), hz = d > 0 ? wz : wz + (q == 0 ? 0 : 1);
                        ColumnSample hc = core.column(hx, hz);
                        if (hc.isOcean()) continue;
                        hits.add(new Hit("sheer wall (>=12 in one block)", hx, Math.max(g, o), hz, Math.abs(d), tag(hc)));
                    }
                }
            }
        }
        // Fluids with open air under or beside them, and trees.
        int y0 = Math.max(minY, gMin - 3), y1 = tMax + 1, H = y1 - y0 + 1;
        BitSet solid = new BitSet(W * W * H), logs = new BitSet(W * W * H);
        Map<String, int[]> fluidChunks = new HashMap<>();
        for (int z = 0; z < W; z++) {
            for (int x = 0; x < W; x++) {
                ChunkAccess c = chunks[(z >> 4) * WIN + (x >> 4)];
                for (int y = y0; y <= Math.min(y1, top[z * W + x]); y++) {
                    BlockState s = c.getBlockState(p.set(bx0 + x, y, bz0 + z));
                    int idx = (z * W + x) * H + (y - y0);
                    if (terrain(s)) solid.set(idx);
                    else if (s.is(BlockTags.LOGS)) logs.set(idx);
                }
            }
        }
        for (int z = lo; z < hi; z++) {
            for (int x = lo; x < hi; x++) {
                ChunkAccess c = chunks[(z >> 4) * WIN + (x >> 4)];
                int wx = bx0 + x, wz = bz0 + z;
                for (int y = Math.max(minY + 1, ground[z * W + x] - 40); y <= top[z * W + x]; y++) {
                    BlockState s = c.getBlockState(p.set(wx, y, wz));
                    if (s.getFluidState().isEmpty()) continue;
                    boolean lava = s.getFluidState().is(net.minecraft.tags.FluidTags.LAVA);
                    String side = null;
                    if (open(c.getBlockState(p.set(wx, y - 1, wz)))) side = "air under";
                    else for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int nx = x + d[0], nz = z + d[1];
                        ChunkAccess nc = chunks[(nz >> 4) * WIN + (nx >> 4)];
                        if (open(nc.getBlockState(p.set(bx0 + nx, y, bz0 + nz)))) { side = "air beside"; break; }
                    }
                    if (side == null) continue;
                    // One finding per chunk and kind, sized by how many blocks leak there.
                    String k = (lava ? "lava " : "water ") + side + "|" + ((wx >> 4) * 31 + (wz >> 4));
                    final int fy = y;
                    int[] f = fluidChunks.computeIfAbsent(k, kk -> new int[] {wx, fy, wz, 0});
                    f[3]++;
                }
            }
        }
        for (var e : fluidChunks.entrySet()) {
            int[] f = e.getValue();
            String kind = e.getKey().substring(0, e.getKey().indexOf('|'));
            hits.add(new Hit((kind.startsWith("lava") ? "lava leaking (" : "water leaking (") + kind.substring(kind.indexOf(' ') + 1) + ")",
                    f[0], f[1], f[2], f[3], tag(core.column(f[0], f[2]))));
        }
        // Floating terrain: solid blocks not joined (face to face) to the window's base layer.
        BitSet reached = new BitSet(W * W * H);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int z = 0; z < W; z++)
            for (int x = 0; x < W; x++) {
                int idx = (z * W + x) * H;
                if (solid.get(idx)) { reached.set(idx); queue.add(idx); }
            }
        flood(solid, reached, queue, W, H);
        for (int z = lo; z < hi; z++) {
            for (int x = lo; x < hi; x++) {
                for (int y = 1; y < H; y++) {
                    int idx = (z * W + x) * H + y;
                    if (!solid.get(idx) || reached.get(idx)) continue;
                    // A floating piece: measure it.
                    int[] stats = piece(solid, reached, idx, W, H);
                    if (stats[4] == 1) continue; // touches the window's edge: may be held up outside it
                    int wx = bx0 + x, wz = bz0 + z, wy = y0 + y;
                    BlockState s = chunks[(z >> 4) * WIN + (x >> 4)].getBlockState(p.set(wx, wy, wz));
                    String block = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
                    hits.add(new Hit("floating terrain", wx, wy, wz, stats[0], tag(core.column(wx, wz)) + " | " + block
                            + (stats[0] <= 3 ? " (1-3 blocks)" : stats[0] <= 30 ? " (4-30)" : " (31+)")));
                }
            }
        }
        // Trees: logs joined (any of 26 neighbours) into pieces; a piece with no log on terrain or on
        // another trunk resting on terrain floats. A log under the ground's top is buried.
        BitSet seen = new BitSet(W * W * H);
        for (int z = lo; z < hi; z++) {
            for (int x = lo; x < hi; x++) {
                int g = ground[z * W + x];
                for (int y = 1; y < H; y++) {
                    int idx = (z * W + x) * H + y;
                    if (!logs.get(idx)) continue;
                    if (y0 + y < g - 1) {
                        // A trunk under a column whose top is terrain several blocks over it.
                        int wx = bx0 + x, wz = bz0 + z;
                        if (y0 + y < g - 3 && !seen.get(idx)) hits.add(new Hit("tree buried under terrain", wx, y0 + y, wz, g - (y0 + y), tag(core.column(wx, wz))));
                    }
                    if (seen.get(idx)) continue;
                    int[] t = tree(logs, solid, seen, idx, W, H);
                    if (t[1] == 0 && t[2] == 0 && t[0] >= 2) {
                        int wx = bx0 + x, wz = bz0 + z;
                        hits.add(new Hit("tree floating", wx, y0 + y, wz, t[0], tag(core.column(wx, wz))));
                    }
                }
            }
        }
        // Structures in the inner chunks against the assets near them.
        for (int cz = 1; cz < WIN - 1; cz++) {
            for (int cx = 1; cx < WIN - 1; cx++) {
                for (Map.Entry<net.minecraft.world.level.levelgen.structure.Structure, StructureStart> e : chunks[cz * WIN + cx].getAllStarts().entrySet()) {
                    StructureStart st = e.getValue();
                    if (!st.isValid()) continue;
                    BoundingBox b = st.getBoundingBox();
                    for (AtlasAssets.Placed a : placed) {
                        int r = (int) (0.7 * a.reach());
                        if (a.x() + r < b.minX() || a.x() - r > b.maxX() || a.z() + r < b.minZ() || a.z() - r > b.maxZ()) continue;
                        if (a.ground() + a.height() < b.minY() || a.ground() > b.maxY()) continue;
                        String id = String.valueOf(BuiltInRegistries.STRUCTURE_TYPE.getKey(e.getKey().type()));
                        hits.add(new Hit("asset-overlaps-structure", b.getCenter().getX(), b.minY(), b.getCenter().getZ(), a.reach(), a.layer() + " x " + id));
                    }
                }
            }
        }
        return (hi - lo) * (hi - lo);
    }

    private static void flood(BitSet solid, BitSet reached, ArrayDeque<Integer> queue, int W, int H) {
        while (!queue.isEmpty()) {
            int idx = queue.poll();
            int y = idx % H, col = idx / H, x = col % W, z = col / W;
            if (y + 1 < H) visit(solid, reached, queue, idx + 1);
            if (y > 0) visit(solid, reached, queue, idx - 1);
            if (x + 1 < W) visit(solid, reached, queue, idx + H);
            if (x > 0) visit(solid, reached, queue, idx - H);
            if (z + 1 < W) visit(solid, reached, queue, idx + W * H);
            if (z > 0) visit(solid, reached, queue, idx - W * H);
        }
    }

    private static void visit(BitSet solid, BitSet reached, ArrayDeque<Integer> queue, int idx) {
        if (solid.get(idx) && !reached.get(idx)) {
            reached.set(idx);
            queue.add(idx);
        }
    }

    /** Marks a floating piece reached; {size, -, -, -, touches the window's edge}. */
    private static int[] piece(BitSet solid, BitSet reached, int start, int W, int H) {
        ArrayDeque<Integer> q = new ArrayDeque<>();
        reached.set(start);
        q.add(start);
        int size = 0, edge = 0;
        while (!q.isEmpty()) {
            int idx = q.poll();
            size++;
            int y = idx % H, col = idx / H, x = col % W, z = col / W;
            if (x == 0 || z == 0 || x == W - 1 || z == W - 1 || y == H - 1) edge = 1;
            if (y + 1 < H) visit(solid, reached, q, idx + 1);
            if (y > 0) visit(solid, reached, q, idx - 1);
            if (x + 1 < W) visit(solid, reached, q, idx + H);
            if (x > 0) visit(solid, reached, q, idx - H);
            if (z + 1 < W) visit(solid, reached, q, idx + W * H);
            if (z > 0) visit(solid, reached, q, idx - W * H);
        }
        return new int[] {size, 0, 0, 0, edge};
    }

    /** One tree's logs: {logs, resting on terrain (1/0), touches the window's edge (1/0)}. */
    private static int[] tree(BitSet logs, BitSet solid, BitSet seen, int start, int W, int H) {
        ArrayDeque<Integer> q = new ArrayDeque<>();
        seen.set(start);
        q.add(start);
        int n = 0, grounded = 0, edge = 0;
        while (!q.isEmpty()) {
            int idx = q.poll();
            n++;
            int y = idx % H, col = idx / H, x = col % W, z = col / W;
            if (x == 0 || z == 0 || x == W - 1 || z == W - 1 || y == 0) edge = 1;
            // Resting: terrain under it or beside it (roots into a bank).
            if (y > 0 && solid.get(idx - 1)) grounded = 1;
            if (x + 1 < W && solid.get(idx + H) || x > 0 && solid.get(idx - H) || z + 1 < W && solid.get(idx + W * H) || z > 0 && solid.get(idx - W * H)) grounded = 1;
            for (int dz = -1; dz <= 1; dz++)
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++) {
                        int nx = x + dx, nz = z + dz, ny = y + dy;
                        if (nx < 0 || nz < 0 || nx >= W || nz >= W || ny < 0 || ny >= H) continue;
                        int ni = (nz * W + nx) * H + ny;
                        if (logs.get(ni) && !seen.get(ni)) {
                            seen.set(ni);
                            q.add(ni);
                        }
                    }
        }
        return new int[] {n, grounded, edge};
    }
}
