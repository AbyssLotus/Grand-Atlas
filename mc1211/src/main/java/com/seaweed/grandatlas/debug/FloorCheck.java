package com.seaweed.grandatlas.debug;

import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.api.FloorPad;
import com.seaweed.grandatlas.api.GrandAtlasFloors;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.Floor;
import com.seaweed.grandatlas.world.CoreHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * The dev "floorCheck" run (system property grandatlas.floorCheck, docs/FLOOR_API.md): generates parts
 * of the floor API's test dimension, {@code grandatlas:test_floor}, up to their features, and checks
 * what the floor promises:
 * <ul>
 *   <li>its terrain isn't the overworld's (the salt);</li>
 *   <li>past the rim there is nothing but air;</li>
 *   <li>under the rim the island has an underside where the floor says, with air below it;</li>
 *   <li>no water or lava stands open to the air beside or under it (it would pour off);</li>
 *   <li>the pad is level;</li>
 *   <li>only the theme's biomes.</li>
 * </ul>
 * Generated: four strips across the rim (east, west, south, north) and the square round the pad.
 * Writes run-floor/grandatlas/floor_check.txt and stops. Use a fresh world (delete run-floor/floor).
 */
public final class FloorCheck {
    private FloorCheck() {}

    public static final ResourceKey<Level> TEST_FLOOR = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "test_floor"));

    public static void run(MinecraftServer server) {
        StringBuilder out = new StringBuilder();
        ServerLevel level = server.getLevel(TEST_FLOOR);
        if (level == null) {
            write(server, "floorCheck: no grandatlas:test_floor in this build (a -Prelease build leaves it out)\n");
            return;
        }
        AtlasCore core = CoreHandle.coreOf(level), over = CoreHandle.coreOf(server.overworld());
        if (core == null || !core.floor().bounded()) {
            write(server, "floorCheck: grandatlas:test_floor is not a bounded Grand Atlas floor (core " + core + ")\n");
            return;
        }
        Floor floor = core.floor();
        out.append(String.format("floorCheck: core seed %d (overworld %d), disc r %.0f, falloff %.0f, rim y %.0f%n",
                core.seed(), over == null ? 0 : over.seed(), floor.radius(), floor.falloff(), floor.rimY()));

        // ---- the salt: the floor's ground against the overworld's
        if (over != null) {
            int same = 0, n = 0;
            for (int x = -1500; x <= 1500; x += 250) {
                for (int z = -1500; z <= 1500; z += 250) {
                    n++;
                    if (Math.abs(core.column(x, z).height() - over.column(x, z).height()) < 1) same++;
                }
            }
            out.append(String.format("salt: %d of %d sample points have the overworld's ground height (want ~0)%n", same, n));
        }

        // ---- generate
        int r = (int) floor.radius();
        List<ChunkPos> chunks = new ArrayList<>();
        int c0 = (r - 320) >> 4, c1 = (r + 96) >> 4;
        for (int c = c0; c <= c1; c++) {
            for (int w = -1; w <= 1; w++) {
                chunks.add(new ChunkPos(c, w));
                chunks.add(new ChunkPos(-c - 1, w));
                chunks.add(new ChunkPos(w, c));
                chunks.add(new ChunkPos(w, -c - 1));
            }
        }
        for (int dz = -3; dz <= 3; dz++)
            for (int dx = -3; dx <= 3; dx++) chunks.add(new ChunkPos(dx, dz));
        long t0 = System.nanoTime();
        List<CompletableFuture<ChunkResult<ChunkAccess>>> futures = new ArrayList<>();
        for (ChunkPos p : chunks) futures.add(level.getChunkSource().getChunkFuture(p.x, p.z, ChunkStatus.FEATURES, true));
        server.managedBlock(() -> futures.stream().allMatch(CompletableFuture::isDone));
        Map<Long, ChunkAccess> got = new HashMap<>();
        for (CompletableFuture<ChunkResult<ChunkAccess>> f : futures) {
            ChunkAccess c = f.join().orElse(null);
            if (c != null) got.put(c.getPos().toLong(), c);
        }
        out.append(String.format("generated %d of %d chunks in %.1f s%n", got.size(), chunks.size(), (System.nanoTime() - t0) / 1e9));

        int minY = level.getMinBuildHeight(), maxY = level.getMaxBuildHeight();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        long voidBlocks = 0, voidColumns = 0, voidNotTree = 0;
        int undersideColumns = 0, undersideOff = 0, holesUnder = 0;
        double undersideErr = 0;
        long openFluid = 0, fluidBlocks = 0;
        List<String> openSamples = new ArrayList<>();
        TreeMap<String, Integer> biomes = new TreeMap<>();
        int nearestFluidToRim = Integer.MAX_VALUE;
        long openNearRim = 0, openToVoid = 0, fluidAtRim = 0;
        List<String> voidFluidSamples = new ArrayList<>();
        TreeMap<String, Integer> voidKinds = new TreeMap<>();
        List<String> voidSamples = new ArrayList<>(), underSamples = new ArrayList<>();
        for (ChunkAccess c : got.values()) {
            int bx = c.getPos().getMinBlockX(), bz = c.getPos().getMinBlockZ();
            for (int dx = 0; dx < 16; dx++) {
                for (int dz = 0; dz < 16; dz++) {
                    int x = bx + dx, z = bz + dz;
                    double e = floor.edge(x + 0.5, z + 0.5);
                    // past the rim (with a margin for the rim's own blocks)
                    if (e < -2) {
                        voidColumns++;
                        for (int y = minY; y < maxY; y++) {
                            BlockState s = c.getBlockState(p.set(x, y, z));
                            if (!s.isAir()) {
                                voidBlocks++;
                                if (!s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS)) voidNotTree++;
                                voidKinds.merge(s.getBlock().getName().getString() + " y" + (y >> 5 << 5), 1, Integer::sum);
                                if (voidSamples.size() < 8 && (voidBlocks % 997) == 1) voidSamples.add(String.format("%d %d %d %s (%.0f past the rim)", x, y, z, s.getBlock().getName().getString(), -e));
                            }
                        }
                        continue;
                    }
                    // the lowest solid block and what is under it
                    int lowest = Integer.MIN_VALUE;
                    for (int y = minY; y < maxY; y++) {
                        BlockState s = c.getBlockState(p.set(x, y, z));
                        if (!s.isAir() && s.getFluidState().isEmpty()) {
                            lowest = y;
                            break;
                        }
                    }
                    if (e > 0 && e < 400 && lowest != Integer.MIN_VALUE && (dx & 3) == 0 && (dz & 3) == 0) {
                        undersideColumns++;
                        double want = Math.max(floor.underside(x + 0.5, z + 0.5), minY);
                        double err = lowest - want;
                        undersideErr += Math.abs(err);
                        if (Math.abs(err) > 3) {
                            undersideOff++;
                            if (underSamples.size() < 10 && (undersideOff % 37) == 1)
                                underSamples.add(String.format("%d %d: lowest %d (%s), planned %.0f, %.0f in from the rim", x, z, lowest,
                                        c.getBlockState(p.set(x, lowest, z)).getBlock().getName().getString(), want, e));
                        }
                    }
                    if (e > 8 && e < 300 && lowest > minY + 4 && (dx & 1) == 0 && (dz & 1) == 0) {
                        // inside the floor the island is solid from its underside up: no gap through it near the bottom
                        for (int y = lowest; y < lowest + 8; y++) {
                            if (c.getBlockState(p.set(x, y, z)).isAir()) {
                                holesUnder++;
                                break;
                            }
                        }
                    }
                    // fluids open to the air beside or under them
                    for (int y = minY; y < maxY; y++) {
                        BlockState s = c.getBlockState(p.set(x, y, z));
                        if (s.getFluidState().isEmpty()) continue;
                        fluidBlocks++;
                        if (e < 6) fluidAtRim++;
                        nearestFluidToRim = Math.min(nearestFluidToRim, (int) e);
                        for (Direction d : new Direction[] {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                            int nx = x + d.getStepX(), ny = y + d.getStepY(), nz = z + d.getStepZ();
                            ChunkAccess nc = got.get(ChunkPos.asLong(nx >> 4, nz >> 4));
                            if (nc == null || ny < minY) continue;
                            if (nc.getBlockState(p.set(nx, ny, nz)).isAir()) {
                                openFluid++;
                                if (e < 400) openNearRim++;
                                double ne = floor.edge(nx + 0.5, nz + 0.5);
                                if (ne < 0 || ny < floor.underside(nx + 0.5, nz + 0.5)) {
                                    openToVoid++;
                                    if (voidFluidSamples.size() < 8) voidFluidSamples.add(String.format("%d %d %d (%s, %.0f in from the rim)", x, y, z, s.getBlock().getName().getString(), e));
                                }
                                if (e < 400 && openSamples.size() < 12 || openSamples.size() < 4) openSamples.add(String.format("%d %d %d (%s, %.0f in from the rim)", x, y, z, s.getBlock().getName().getString(), e));
                                break;
                            }
                        }
                    }
                    if ((dx & 3) == 0 && (dz & 3) == 0) {
                        int top = c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, dx, dz);
                        Holder<Biome> b = c.getNoiseBiome(dx >> 2, Math.max(minY, top) >> 2, dz >> 2);
                        biomes.merge(b.unwrapKey().map(k -> k.location().toString()).orElse("?"), 1, Integer::sum);
                    }
                }
            }
        }
        out.append(String.format("void: %d columns past the rim, %d non-air blocks in them, %d of them not a tree's leaves or logs leaning out (want 0)%n",
                voidColumns, voidBlocks, voidNotTree));
        out.append(String.format("underside: %d columns within 400 of the rim, lowest block within 3 of the planned underside in %d (mean error %.1f); %d columns with a gap in their bottom 8 blocks%n",
                undersideColumns, undersideColumns - undersideOff, undersideColumns == 0 ? 0 : undersideErr / undersideColumns, holesUnder));
        voidKinds.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(12)
                .forEach(en -> out.append(String.format("  past the rim: %-40s %d%n", en.getKey(), en.getValue())));
        for (String s : voidSamples) out.append("  past the rim at ").append(s).append('\n');
        for (String s : underSamples) out.append("  underside off: ").append(s).append('\n');
        out.append(String.format("fluids: %d fluid blocks, %d open to the air beside or under them (%d within 400 of the rim); nearest fluid %d blocks in from the rim%n",
                fluidBlocks, openFluid, openNearRim, nearestFluidToRim));
        for (String s : openSamples) out.append("  open: ").append(s).append('\n');
        out.append(String.format("fluids into the void (open toward air past the rim or under the underside): %d (want 0); fluid blocks within 6 of the rim: %d%n",
                openToVoid, fluidAtRim));
        for (String s : voidFluidSamples) out.append("  into the void: ").append(s).append('\n');

        // ---- the pad
        List<FloorPad> pads = GrandAtlasFloors.pads(level);
        for (FloorPad pad : pads) {
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, n = 0;
            for (int x = pad.x() - pad.radius(); x <= pad.x() + pad.radius(); x += 2) {
                for (int z = pad.z() - pad.radius(); z <= pad.z() + pad.radius(); z += 2) {
                    if (Math.hypot(x - pad.x(), z - pad.z()) > pad.radius()) continue;
                    ChunkAccess c = got.get(ChunkPos.asLong(x >> 4, z >> 4));
                    if (c == null) continue;
                    int y = groundTop(c, p, x, z, minY, maxY);
                    lo = Math.min(lo, y);
                    hi = Math.max(hi, y);
                    n++;
                }
            }
            out.append(String.format("pad at %d %d r %d: level %s; ground over %d points from y %d to %d (want one level)%n",
                    pad.x(), pad.z(), pad.radius(), pad.y().map(String::valueOf).orElse("?"), n, lo, hi));
        }

        // ---- biomes
        out.append("biomes at the surface (sample points):\n");
        biomes.forEach((k, v) -> out.append(String.format("  %-40s %d%n", k, v)));
        out.append("theme: ").append(GrandAtlasFloors.theme(level).biomes()).append('\n');
        out.append(String.format("api: surfaceHeight(0, 0) = %s, isOnFloor(%d, 0) = %s, isOnFloor(%d, 0) = %s%n",
                GrandAtlasFloors.surfaceHeight(level, 0, 0), r - 300, GrandAtlasFloors.isOnFloor(level, r - 300, 0),
                r + 200, GrandAtlasFloors.isOnFloor(level, r + 200, 0)));
        write(server, out.toString());
    }

    /** The top block of the ground itself: not leaves, logs, plants or snow. */
    private static int groundTop(ChunkAccess c, BlockPos.MutableBlockPos p, int x, int z, int minY, int maxY) {
        for (int y = Math.min(maxY - 1, c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15)); y > minY; y--) {
            BlockState s = c.getBlockState(p.set(x, y, z));
            if (s.isAir() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.canBeReplaced() || !s.getFluidState().isEmpty()) continue;
            return y;
        }
        return minY;
    }

    private static void write(MinecraftServer server, String report) {
        GrandAtlas.LOG.info("[floor check]\n{}", report);
        try {
            Path out = server.getServerDirectory().resolve("grandatlas").resolve("floor_check.txt");
            Files.createDirectories(out.getParent());
            Files.writeString(out, report);
        } catch (Exception e) {
            GrandAtlas.LOG.error("[floor check] write failed", e);
        }
    }
}
