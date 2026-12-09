package com.seaweed.grandatlas.debug;

import com.mojang.datafixers.util.Pair;
import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.village.YapplingPlan;
import com.seaweed.grandatlas.world.CoreHandle;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;

/**
 * The dev "villageCheck" run (system property grandatlas.villageCheck): the nearest Yappling village to
 * the world's middle, generated in full and checked block by block, then stops.
 * <ul>
 * <li>The game's own search ({@code /locate}) must find the village the plan finds (their grids agree).</li>
 * <li>Every piece: how many of its template's blocks stand in the world as the template has them.</li>
 * <li>Each building's footprint: columns with air under its bottom layer (hanging over a drop).</li>
 * <li>Trees and leaves inside the walls that no build put there; road cells that got their road.</li>
 * <li>The wall's height steps from piece to piece; the entities (cushions, animals, armour stands) placed.</li>
 * </ul>
 * Writes grandatlas/village_check.txt under the game folder.
 */
public final class VillageCheck {
    private VillageCheck() {}

    public static void run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        AtlasCore core = CoreHandle.coreOf(level);
        List<String> out = new ArrayList<>();
        if (core == null) {
            GrandAtlas.LOG.error("[village check] no Grand Atlas core on the overworld");
            return;
        }
        long seed = level.getSeed();
        String at = System.getProperty("grandatlas.villageAt", "");
        int sx = 0, sz = 0;
        if (at.contains(":")) {
            sx = Integer.parseInt(at.split(":")[0].trim());
            sz = Integer.parseInt(at.split(":")[1].trim());
        }
        // The nearest plans, cell by cell outward.
        int want = Integer.getInteger("grandatlas.villageCount", 3);
        List<YapplingPlan.Plan> plans = new ArrayList<>();
        int ci = Math.floorDiv(Math.floorDiv(sx, 16), YapplingPlan.SPACING), cj = Math.floorDiv(Math.floorDiv(sz, 16), YapplingPlan.SPACING);
        for (int r = 0; r <= 40 && plans.size() < want; r++) {
            for (int i = ci - r; i <= ci + r; i++) {
                for (int j = cj - r; j <= cj + r; j++) {
                    if (Math.max(Math.abs(i - ci), Math.abs(j - cj)) != r) continue;
                    int[] c = YapplingPlan.cellChunk(seed, i * YapplingPlan.SPACING, j * YapplingPlan.SPACING);
                    YapplingPlan.Plan p = YapplingPlan.at(core, seed, c[0], c[1]);
                    if (p != null && plans.size() < want) plans.add(p);
                }
            }
        }
        if (plans.isEmpty()) {
            out.add("no village within 40 cells");
            write(level, out);
            return;
        }
        for (YapplingPlan.Plan plan : plans) check(server, level, core, seed, plan, out);
        write(level, out);
    }

    private static void check(MinecraftServer server, ServerLevel level, AtlasCore core, long seed, YapplingPlan.Plan plan, List<String> out) {
        out.add("");
        Map<String, Integer> census = new TreeMap<>();
        for (YapplingPlan.Placement p : plan.pieces()) census.merge(p.kind().name(), 1, Integer::sum);
        out.add(String.format("village at %d %d (%s, turned %d, level %d), %d wards, box %d %d to %d %d, %d roads: %s",
                plan.cx(), plan.cz(), plan.biome(), plan.rotation(), plan.level(), plan.wards().size(), plan.minX(), plan.minZ(), plan.maxX(), plan.maxZ(), plan.roads().size(), census));

        // The game's search must find the same one.
        Holder<Structure> holder = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "yappling_village")));
        Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator()
                .findNearestMapStructure(level, HolderSet.direct(holder), new BlockPos(plan.cx(), 100, plan.cz()), 4, false);
        out.add("locate: " + (found == null ? "nothing found" : found.getFirst().getX() + " " + found.getFirst().getZ()
                + (Math.abs(found.getFirst().getX() - plan.cx()) <= 40 && Math.abs(found.getFirst().getZ() - plan.cz()) <= 40 ? " (the plan's)" : " (NOT the plan's)")));

        // Generate it all.
        long t0 = System.currentTimeMillis();
        ServerChunkCache cache = level.getChunkSource();
        List<CompletableFuture<ChunkResult<ChunkAccess>>> futures = new ArrayList<>();
        for (int cz = Math.floorDiv(plan.minZ(), 16) - 1; cz <= Math.floorDiv(plan.maxZ(), 16) + 1; cz++)
            for (int cx = Math.floorDiv(plan.minX(), 16) - 1; cx <= Math.floorDiv(plan.maxX(), 16) + 1; cx++)
                futures.add(cache.getChunkFuture(cx, cz, ChunkStatus.FULL, true));
        server.managedBlock(() -> futures.stream().allMatch(CompletableFuture::isDone));
        out.add(String.format("generated %d chunks in %.1f s", futures.size(), (System.currentTimeMillis() - t0) / 1000.0));

        // Each piece against its template.
        Set<Long> built = new HashSet<>(); // columns a build covers
        Map<String, int[]> worst = new TreeMap<>();
        int pieceIssues = 0;
        Map<String, Integer> fills = new TreeMap<>(), swaps = new TreeMap<>();
        for (YapplingPlan.Placement p : plan.pieces()) {
            CompoundTag t = template(server, p.kind().template);
            if (t == null) {
                out.add("  MISSING template " + p.kind().template);
                continue;
            }
            Rotation rot = Rotation.values()[p.rotation()];
            StructurePlaceSettings s = new StructurePlaceSettings().setRotation(rot);
            ListTag size = t.getList("size", 3);
            BlockPos b0min = rotatedMin(s, size.getInt(0), size.getInt(2));
            BlockPos origin = new BlockPos(p.x0() - b0min.getX(), p.baseY(), p.z0() - b0min.getZ());
            ListTag pal = t.getList("palette", 10);
            BlockState[] states = new BlockState[pal.size()];
            for (int i = 0; i < pal.size(); i++) states[i] = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), pal.getCompound(i)).rotate(rot);
            int solid = 0, same = 0, airWant = 0, airFilled = 0;
            for (net.minecraft.nbt.Tag bt : t.getList("blocks", 10)) {
                CompoundTag b = (CompoundTag) bt;
                ListTag pos = b.getList("pos", 3);
                BlockPos w = StructureTemplate.calculateRelativePosition(s, new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2))).offset(origin);
                BlockState want = states[b.getInt("state")];
                BlockState got = level.getBlockState(w);
                built.add(BlockPos.asLong(w.getX(), 0, w.getZ()));
                if (want.isAir()) {
                    airWant++;
                    if (!got.isAir()) {
                        airFilled++;
                        fills.merge((p.kind().wall() ? "walls" : p.kind().name()) + ": " + BuiltInRegistries.BLOCK.getKey(got.getBlock()).getPath(), 1, Integer::sum);
                    }
                } else {
                    solid++;
                    if (got.getBlock() == want.getBlock()) same++;
                    else swaps.merge(p.kind() + ": " + BuiltInRegistries.BLOCK.getKey(want.getBlock()).getPath() + " -> " + BuiltInRegistries.BLOCK.getKey(got.getBlock()).getPath(), 1, Integer::sum);
                }
            }
            double pct = solid == 0 ? 100 : 100.0 * same / solid;
            // Hanging: footprint columns whose block under the bottom layer is air.
            int hanging = 0, cols = 0;
            if (!p.kind().wall() || true) {
                for (int z = p.z0(); z < p.z1(); z++) {
                    for (int x = p.x0(); x < p.x1(); x++) {
                        cols++;
                        if (level.getBlockState(new BlockPos(x, p.baseY() - 1, z)).isAir()) hanging++;
                    }
                }
            }
            if (pct < 97 || airFilled * 50 > Math.max(1, airWant) || hanging * 20 > cols) {
                pieceIssues++;
                if (pieceIssues <= 25) out.add(String.format("  %s at %d %d %d (turn %d): %.1f%% of %d blocks as built, %d of %d air cells filled, %d of %d columns hanging",
                        p.kind(), (p.x0() + p.x1()) / 2, p.groundY(), (p.z0() + p.z1()) / 2, p.rotation(), pct, solid, airFilled, airWant, hanging, cols));
            }
            int[] wk = worst.computeIfAbsent(p.kind().wall() ? "walls" : p.kind().name(), k -> new int[] {1000, 0, 0});
            wk[0] = Math.min(wk[0], (int) Math.floor(pct * 10));
            wk[1] += 1;
            wk[2] += hanging;
        }
        fills.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(25).forEach(e -> out.add("  air filled by " + e.getKey() + " x" + e.getValue()));
        swaps.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(25).forEach(e -> out.add("  block changed " + e.getKey() + " x" + e.getValue()));
        out.add("pieces with issues: " + pieceIssues + " of " + plan.pieces().size());
        for (Map.Entry<String, int[]> e : worst.entrySet()) {
            out.add(String.format("  %s: %d placed, worst %.1f%% as built, %d hanging columns in all", e.getKey(), e.getValue()[1], e.getValue()[0] / 10.0, e.getValue()[2]));
        }

        // The land inside the walls: its top block's range (level +- 1 wanted), off the builds and roads.
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        String loAt = "", hiAt = "";
        Map<Integer, Integer> hist = new TreeMap<>();
        for (int[] w : plan.wards()) {
            for (int z = w[1] + 5; z < w[3] - 5; z += 2) {
                for (int x = w[0] + 5; x < w[2] - 5; x += 2) {
                    if (built.contains(BlockPos.asLong(x, 0, z))) continue;
                    int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
                    hist.merge(y - plan.level(), 1, Integer::sum);
                    if (y < lo) { lo = y; loAt = x + " " + z + " " + BuiltInRegistries.BLOCK.getKey(level.getBlockState(new BlockPos(x, y, z)).getBlock()).getPath(); }
                    if (y > hi) { hi = y; hiAt = x + " " + z + " " + BuiltInRegistries.BLOCK.getKey(level.getBlockState(new BlockPos(x, y, z)).getBlock()).getPath(); }
                }
            }
        }
        out.add("ground inside the walls (open ground): " + lo + ".." + hi + " (level " + plan.level() + "; lowest at " + loAt + ", highest at " + hiAt + "); off level: " + hist);

        // Post tops: on each side no wall joins, a slab in the middle and three stairs outside.
        int trims = 0, trimOk = 0;
        for (YapplingPlan.Placement p : plan.pieces()) {
            if (!p.kind().post() || p.open() == 0) continue;
            int y = p.baseY() + 8;
            for (int d = 0; d < 4; d++) {
                if ((p.open() >> d & 1) == 0) continue;
                trims++;
                int sx2 = d == 1 ? 1 : d == 3 ? -1 : 0, sz2 = d == 2 ? 1 : d == 0 ? -1 : 0;
                BlockPos mid = new BlockPos(p.x0() + 1 + sx2, y, p.z0() + 1 + sz2);
                boolean ok = level.getBlockState(mid).is(Blocks.SMOOTH_SANDSTONE_SLAB);
                for (int k = -1; k <= 1; k++) {
                    BlockPos st = mid.offset(sx2 + (sx2 == 0 ? k : 0), 0, sz2 + (sz2 == 0 ? k : 0));
                    ok &= level.getBlockState(st).is(Blocks.SMOOTH_SANDSTONE_STAIRS) || level.getBlockState(st).is(Blocks.SMOOTH_SANDSTONE_SLAB);
                }
                if (ok) trimOk++;
                else if (trims - trimOk <= 3) out.add("  post trim missing at " + mid.toShortString() + " (side " + d + ")");
            }
        }
        out.add("post tops trimmed: " + trimOk + " of " + trims + " open sides");

        // Containers: chests and barrels with a loot table to roll, shelves filled.
        Map<String, Integer> boxes = new TreeMap<>();
        for (int cz = Math.floorDiv(plan.minZ(), 16); cz <= Math.floorDiv(plan.maxZ(), 16); cz++) {
            for (int cx = Math.floorDiv(plan.minX(), 16); cx <= Math.floorDiv(plan.maxX(), 16); cx++) {
                for (net.minecraft.world.level.block.entity.BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
                    String id = BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getPath();
                    CompoundTag tag = be.saveWithoutMetadata(level.registryAccess());
                    if (be instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity) {
                        String t = tag.getString("LootTable");
                        boxes.merge(id + (t.isEmpty() ? " (fixed items " + tag.getList("Items", 10).size() + ")" : " -> " + t.substring(t.lastIndexOf('/') + 1)), 1, Integer::sum);
                    } else if (id.endsWith("_shelf")) {
                        ListTag items = tag.getList("Items", 10);
                        StringBuilder sb = new StringBuilder(id + " [");
                        for (int i = 0; i < items.size(); i++) sb.append(i > 0 ? " " : "").append(items.getCompound(i).getString("id").replace("minecraft:", ""));
                        boxes.merge(sb.append("]").toString(), 1, Integer::sum);
                    }
                }
            }
        }
        out.add("containers: " + boxes);

        // The bell's lamps under its path.
        YapplingPlan.Placement bellP = plan.pieces().get(0);
        int lamps = 0;
        for (int z = bellP.z0(); z < bellP.z1(); z++) for (int x = bellP.x0(); x < bellP.x1(); x++) if (level.getBlockState(new BlockPos(x, bellP.baseY() + 1, z)).is(Blocks.SEA_LANTERN)) lamps++;
        out.add("sea lanterns under the bell's path: " + lamps + " (16 in the build)");

        // Trees inside the walls, roads.
        int logs = 0, leaves = 0, roadCells = 0, roadDone = 0;
        BlockPos firstTree = null;
        for (int z = plan.minZ() + 3; z < plan.maxZ() - 3; z++) {
            for (int x = plan.minX() + 3; x < plan.maxX() - 3; x++) {
                if (!plan.inside(x, z, -3)) continue;
                boolean road = false;
                for (YapplingPlan.Road r : plan.roads()) road |= r.contains(x, z);
                int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z);
                if (road && !built.contains(BlockPos.asLong(x, 0, z))) {
                    roadCells++;
                    BlockState g = level.getBlockState(new BlockPos(x, top - 1, z));
                    if (g.is(Blocks.DIRT_PATH) || g.is(Blocks.SMOOTH_SANDSTONE)) roadDone++;
                }
                if (built.contains(BlockPos.asLong(x, 0, z))) continue;
                for (int y = top - 1; y > top - 30; y--) {
                    BlockState st = level.getBlockState(new BlockPos(x, y, z));
                    if (st.is(BlockTags.LOGS)) {
                        logs++;
                        if (firstTree == null) firstTree = new BlockPos(x, y, z);
                    } else if (st.is(BlockTags.LEAVES)) leaves++;
                    else if (st.isSolid()) break;
                }
            }
        }
        out.add(String.format("inside the walls, off the builds: %d log and %d leaf blocks%s; road: %d of %d cells laid",
                logs, leaves, firstTree == null ? "" : " (first log at " + firstTree.toShortString() + ")", roadDone, roadCells));

        // Entities.
        Map<String, Integer> ents = new TreeMap<>();
        for (Entity e : level.getAllEntities()) {
            BlockPos b = e.blockPosition();
            if (plan.inside(b.getX(), b.getZ(), 0))
                ents.merge(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath(), 1, Integer::sum);
        }
        out.add("entities inside: " + ents);
        YapplingPlan.Placement bell = plan.pieces().get(0);
        out.add(String.format("teleport: /tp @s %d %d %d", bell.x1() + 6, bell.groundY() + 12, (bell.z0() + bell.z1()) / 2));
    }

    private static BlockPos rotatedMin(StructurePlaceSettings s, int sx, int sz) {
        BlockPos a = StructureTemplate.calculateRelativePosition(s, BlockPos.ZERO);
        BlockPos b = StructureTemplate.calculateRelativePosition(s, new BlockPos(sx - 1, 0, sz - 1));
        return new BlockPos(Math.min(a.getX(), b.getX()), 0, Math.min(a.getZ(), b.getZ()));
    }

    private static CompoundTag template(MinecraftServer server, String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "structure/yappling/" + name + ".nbt");
        try (InputStream in = server.getResourceManager().getResourceOrThrow(id).open()) {
            return NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        } catch (Exception e) {
            return null;
        }
    }

    private static void write(ServerLevel level, List<String> out) {
        for (String s : out) GrandAtlas.LOG.info("[village check] {}", s);
        try {
            Path dir = level.getServer().getServerDirectory().resolve("grandatlas");
            Files.createDirectories(dir);
            Files.write(dir.resolve("village_check.txt"), out);
        } catch (Exception e) {
            GrandAtlas.LOG.warn("[village check] could not write the report: {}", e.toString());
        }
    }
}
