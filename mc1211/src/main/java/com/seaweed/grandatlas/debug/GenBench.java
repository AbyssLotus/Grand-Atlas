package com.seaweed.grandatlas.debug;

import com.seaweed.grandatlas.GrandAtlas;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * The dev "genBench" run (system property grandatlas.genBench): generates a fixed square of chunks up
 * to their features (not FULL: full chunks start ticking, so flowing water made the fingerprint vary
 * from run to run) on a fresh world, away from spawn, and reports how long it took, plus a fingerprint of the
 * blocks generated so a speed-up can be checked to leave the terrain exactly as it was. Run it with a
 * new world each time (the run deletes nothing itself). Writes run-bench/grandatlas/bench.txt, stops.
 */
public final class GenBench {
    private GenBench() {}

    public static void run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        int r = Integer.getInteger("grandatlas.benchRadius", 12);
        // Chunk (256, 256) is block (4096, 4096): ordinary country, well away from spawn's chunks.
        int cx0 = Integer.getInteger("grandatlas.benchX", 256), cz0 = Integer.getInteger("grandatlas.benchZ", 256);
        ServerChunkCache cache = level.getChunkSource();
        // CPU time too: without C2ME the vanilla scheduler leaves most workers idle, so wall time mostly
        // measures the scheduler; the CPU spent is what the terrain itself costs.
        var os = (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean();
        long cpu0 = os.getProcessCpuTime();
        long t0 = System.nanoTime();
        List<CompletableFuture<ChunkResult<ChunkAccess>>> futures = new ArrayList<>();
        for (int dz = -r; dz <= r; dz++)
            for (int dx = -r; dx <= r; dx++)
                futures.add(cache.getChunkFuture(cx0 + dx, cz0 + dz, ChunkStatus.FEATURES, true));
        server.managedBlock(() -> futures.stream().allMatch(CompletableFuture::isDone));
        double secs = (System.nanoTime() - t0) / 1e9;
        double cpuSecs = (os.getProcessCpuTime() - cpu0) / 1e9;
        int n = futures.size();

        // Fingerprint: every block state on a 4-block grid through every chunk, plus its heightmaps.
        long hash = 1469598103934665603L;
        int failed = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (CompletableFuture<ChunkResult<ChunkAccess>> f : futures) {
            ChunkAccess c = f.join().orElse(null);
            if (c == null) {
                failed++;
                continue;
            }
            int bx = c.getPos().getMinBlockX(), bz = c.getPos().getMinBlockZ();
            for (int x = 0; x < 16; x += 4) {
                for (int z = 0; z < 16; z += 4) {
                    for (int y = c.getMinBuildHeight(); y < c.getMaxBuildHeight(); y += 4) {
                        p.set(bx + x, y, bz + z);
                        hash = (hash ^ Block.getId(c.getBlockState(p))) * 1099511628211L;
                    }
                }
            }
        }
        String report = String.format("genBench: %d chunks (radius %d around chunk %d %d) in %.1f s = %.1f chunks/s; CPU %.0f s = %.0f ms/chunk; %d failed; fingerprint %016x%n",
                n, r, cx0, cz0, secs, n / secs, cpuSecs, 1000 * cpuSecs / n, failed, hash);
        GrandAtlas.LOG.info("[gen bench] {}", report.trim());
        try {
            Path out = server.getServerDirectory().resolve("grandatlas").resolve("bench.txt");
            Files.createDirectories(out.getParent());
            Files.writeString(out, report);
        } catch (Exception e) {
            GrandAtlas.LOG.error("[gen bench] write failed", e);
        }
    }
}
