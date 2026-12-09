package com.seaweed.grandatlas.world.region;

import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.GrandAtlasConfig;
import com.seaweed.grandatlas.api.FloorConfig;
import com.seaweed.grandatlas.api.FloorRegions;
import com.seaweed.grandatlas.api.RegionInfo;
import com.seaweed.grandatlas.api.RegionSocket;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.ColumnSample;
import com.seaweed.grandatlas.core.region.Region;
import com.seaweed.grandatlas.core.region.RegionDef;
import com.seaweed.grandatlas.core.region.RegionMap;
import com.seaweed.grandatlas.core.region.RegionPlacer;
import com.seaweed.grandatlas.core.region.RegionWorld;
import com.seaweed.grandatlas.core.region.RegionsSpec;
import com.seaweed.grandatlas.world.AtlasBiomeSource;
import com.seaweed.grandatlas.world.CoreHandle;
import com.seaweed.grandatlas.world.Floors;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

/**
 * The regions of the running server (docs/REGIONS.md): a {@link RegionWorld} per Grand Atlas level that
 * has a {@code regions} block, from a floor's config or from the world's own dimension file (the latter
 * only while {@code [regions] enabled} is on). A floor's map is built as the server starts (the log
 * lists it); an endless world builds each 1024-block area the first time anything asks.
 */
public final class Regions {
    private Regions() {}

    private static final Map<ResourceKey<Level>, Optional<Built>> WORLDS = new ConcurrentHashMap<>();

    /** A level's regions, with the region types they were built from. */
    public record Built(RegionWorld world, AtlasCore core, Map<String, RegionType> types) {
        /** The API's view of a region of one of this world's maps. */
        public RegionInfo info(RegionMap m, Region r) {
            double reach = r.reach();
            long parent = r.parent() < 0 ? -1 : m.id(r.parent());
            return new RegionInfo(m.id(r.index()), ResourceLocation.parse(r.def().id()), r.depth(), parent, r.x(), r.z(), 2 * r.a(), 2 * r.b(),
                    r.angle(), (int) Math.floor(r.x() - reach), (int) Math.floor(r.z() - reach), (int) Math.ceil(r.x() + reach),
                    (int) Math.ceil(r.z() + reach), r.nameSeed(), r.closest());
        }

        /** The API's view of a socket: on the first air block over the planned ground. */
        public RegionSocket socket(RegionMap m, RegionMap.Socket s) {
            int x = (int) Math.floor(s.x()), z = (int) Math.floor(s.z());
            return new RegionSocket(s.name(), s.on(), new BlockPos(x, core.column(x, z).surfaceY() + 1, z), m.id(s.region()));
        }
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(DataPackRegistryEvent.NewRegistry.class, e -> {
            e.dataPackRegistry(RegionType.REGISTRY, RegionType.CODEC);
            e.dataPackRegistry(ThemeType.REGISTRY, ThemeType.CODEC);
            e.dataPackRegistry(RealmType.REGISTRY, RealmType.CODEC);
        });
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, e -> startAll(e.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, e -> WORLDS.clear());
        RegionCommands.register();
    }

    private static void startAll(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) of(level); // floors build their map now; endless worlds just get ready
    }

    /** A level's regions, or null if it has none. */
    public static @Nullable Built of(ServerLevel level) {
        Optional<Built> b = WORLDS.get(level.dimension());
        if (b == null) {
            synchronized (WORLDS) {
                b = WORLDS.get(level.dimension());
                if (b == null) {
                    b = Optional.ofNullable(build(level, null));
                    WORLDS.put(level.dimension(), b);
                }
            }
        }
        return b.orElse(null);
    }

    /** A fresh build for a level, not kept: with {@code using} in place of its own regions block if given (the checks use both). */
    public static @Nullable Built rebuild(ServerLevel level, @Nullable FloorRegions using) {
        return build(level, using);
    }

    private static @Nullable Built build(ServerLevel level, @Nullable FloorRegions using) {
        AtlasCore core = CoreHandle.coreOf(level);
        BiomeSource source = level.getChunkSource().getGenerator().getBiomeSource();
        AtlasBiomeSource atlas = AtlasBiomeSource.unwrap(source);
        if (core == null || atlas == null) return null;
        FloorConfig floorConfig = Floors.of(level);
        FloorRegions fr = using;
        if (fr == null && floorConfig != null) fr = floorConfig.regions().orElse(null);
        if (fr == null && floorConfig == null && GrandAtlasConfig.regionsEnabled()) fr = atlas.regions().orElse(null);
        if (fr == null) return null;

        Registry<RegionType> types = level.registryAccess().registryOrThrow(RegionType.REGISTRY);
        Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        Map<String, RegionDef> defs = new HashMap<>();
        Map<String, RegionType> byId = new HashMap<>();
        for (Map.Entry<ResourceKey<RegionType>, RegionType> e : types.entrySet()) {
            String id = e.getKey().location().toString();
            byId.put(id, e.getValue());
            defs.put(id, def(id, e.getValue(), biomes));
        }
        List<RegionsSpec.Count> guaranteed = new ArrayList<>();
        for (FloorRegions.Count c : fr.guaranteed()) guaranteed.add(new RegionsSpec.Count(c.region().toString(), c.count()));
        List<RegionsSpec.Weighted> fill = new ArrayList<>();
        for (FloorRegions.Weighted w : fr.fill()) fill.add(new RegionsSpec.Weighted(w.region().toString(), w.weight()));
        for (var c : fr.guaranteed()) if (!defs.containsKey(c.region().toString())) GrandAtlas.LOG.warn("Grand Atlas regions for {}: no region type {}", level.dimension().location(), c.region());
        for (var w : fr.fill()) if (!defs.containsKey(w.region().toString())) GrandAtlas.LOG.warn("Grand Atlas regions for {}: no region type {}", level.dimension().location(), w.region());
        RegionsSpec spec = new RegionsSpec(guaranteed, fill, fr.density(), fr.maxDepth(), fr.spacing(), defs);

        Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
        RegionPlacer.Probe probe = (x, z) -> {
            ColumnSample col = core.column(x, z);
            boolean wet = !Double.isNaN(col.water()) && col.water() > col.height() + 0.3 || col.isOcean();
            Holder<Biome> h = source.getNoiseBiome(x >> 2, col.surfaceY() >> 2, z >> 2, sampler);
            // A meso site (a caldera, tor hills) or a set piece already stands here: no region on it.
            boolean taken = col.site() != null || core.setPieces().nearColumn(x, z);
            return new RegionPlacer.Sample(col.height(), wet, biomes.getId(h.value()), 0, taken);
        };
        long seed = core.seed() ^ FloorConfig.salt(level.dimension().location().toString());
        long t0 = System.nanoTime();
        RegionWorld world = new RegionWorld(core.floor(), spec, seed, probe, core.world().themes());
        if (world.bounded()) {
            RegionMap map = world.whole();
            Map<String, Integer> counts = new java.util.TreeMap<>();
            for (Region r : map.regions()) counts.merge(r.def().id(), 1, Integer::sum);
            GrandAtlas.LOG.info("Grand Atlas regions for {}: {} regions, {} sockets in {} ms ({})", level.dimension().location(), map.regions().size(),
                    map.sockets().size(), (System.nanoTime() - t0) / 1_000_000, counts);
            for (String note : map.notes()) GrandAtlas.LOG.warn("Grand Atlas regions for {}: {}", level.dimension().location(), note);
        } else {
            GrandAtlas.LOG.info("Grand Atlas regions for {}: on, {} guaranteed and {} fill types, each {}-block area built when first asked",
                    level.dimension().location(), guaranteed.size(), fill.size(), RegionWorld.AREA);
        }
        return new Built(world, core, Map.copyOf(byId));
    }

    /** A datapack region type as the core's definition, its biome list resolved to biome numbers. */
    private static RegionDef def(String id, RegionType t, Registry<Biome> biomes) {
        RegionType.Land l = t.land();
        java.util.function.IntPredicate biome;
        if (l.biomes().isEmpty()) {
            biome = b -> true;
        } else {
            BitSet ok = new BitSet();
            for (String entry : l.biomes()) {
                if (entry.startsWith("#")) {
                    TagKey<Biome> tag = TagKey.create(Registries.BIOME, ResourceLocation.parse(entry.substring(1)));
                    biomes.getTag(tag).ifPresentOrElse(set -> set.forEach(h -> ok.set(biomes.getId(h.value()))),
                            () -> GrandAtlas.LOG.warn("Grand Atlas region {}: biome tag {} is empty or unknown", id, entry));
                } else {
                    Biome b = biomes.get(ResourceLocation.parse(entry));
                    if (b == null) GrandAtlas.LOG.warn("Grand Atlas region {}: unknown biome {}", id, entry);
                    else ok.set(biomes.getId(b));
                }
            }
            biome = b -> b >= 0 && ok.get(b);
        }
        RegionDef.Land.Water water = switch (l.water().toLowerCase(Locale.ROOT)) {
            case "avoid" -> RegionDef.Land.Water.AVOID;
            case "near" -> RegionDef.Land.Water.NEAR;
            default -> RegionDef.Land.Water.ANY;
        };
        RegionDef.Land land = new RegionDef.Land(biome, l.minHeight().orElse(Double.NaN), l.maxHeight().orElse(Double.NaN), water,
                RegionType.lo(l.slope(), 0), l.slope().size() > 1 ? l.slope().get(1) : Double.NaN);
        if (l.biomes().isEmpty() && l.minHeight().isEmpty() && l.maxHeight().isEmpty() && water == RegionDef.Land.Water.ANY && l.slope().isEmpty()) {
            land = RegionDef.Land.ANY;
        }
        RegionDef.Overlap overlap = switch (t.overlap().toLowerCase(Locale.ROOT)) {
            case "any" -> RegionDef.Overlap.ANY;
            case "children" -> RegionDef.Overlap.CHILDREN;
            default -> RegionDef.Overlap.NONE;
        };
        List<RegionDef.Child> children = new ArrayList<>();
        for (RegionType.Child c : t.children()) {
            int min = c.count().get(0), max = c.count().get(c.count().size() - 1);
            children.add(new RegionDef.Child(c.region().toString(), min, max, c.chance()));
        }
        List<RegionDef.SocketDef> sockets = new ArrayList<>();
        for (RegionType.Socket s : t.sockets()) sockets.add(new RegionDef.SocketDef(s.name(), s.on(), s.count()));
        Map<String, Double> themes = new HashMap<>();
        t.themes().forEach((k, v) -> themes.put(k.toString(), v));
        return new RegionDef(id, RegionType.lo(t.size(), 64), RegionType.hi(t.size(), 64), RegionType.lo(t.aspect(), 0.5),
                RegionType.hi(t.aspect(), 0.9), land, overlap, children, sockets, t.reserve(), t.onPad(), themes, t.themeOnly());
    }
}
