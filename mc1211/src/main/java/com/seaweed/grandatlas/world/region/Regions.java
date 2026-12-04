package com.seaweed.grandatlas.world.region;

import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.api.FloorConfig;
import com.seaweed.grandatlas.api.FloorRegions;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.ColumnSample;
import com.seaweed.grandatlas.core.region.RegionDef;
import com.seaweed.grandatlas.core.region.RegionMap;
import com.seaweed.grandatlas.core.region.RegionPlacer;
import com.seaweed.grandatlas.core.region.RegionsSpec;
import com.seaweed.grandatlas.world.CoreHandle;
import com.seaweed.grandatlas.world.Floors;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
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
 * The region maps of the running server (docs/REGIONS_PLAN.md): one per floor whose config has a
 * {@code regions} block, built from the floor's terrain plan, its config and the {@code grandatlas:region}
 * datapack registry. Built as the server starts (the log lists what was placed and anything the placer
 * had to say), or on first use if something asks earlier. Phase R1: the map changes no terrain.
 */
public final class Regions {
    private Regions() {}

    private static final Map<ResourceKey<Level>, Built> MAPS = new ConcurrentHashMap<>();

    /** A level's map, with the region types it was built from, and the API's view of its regions and sockets. */
    public record Built(RegionMap map, Map<String, RegionType> types, List<com.seaweed.grandatlas.api.RegionInfo> infos,
                        List<com.seaweed.grandatlas.api.RegionSocket> sockets) {}

    private static final Built NONE = new Built(RegionMap.EMPTY, Map.of(), List.of(), List.of());

    public static void register(IEventBus modBus) {
        modBus.addListener(DataPackRegistryEvent.NewRegistry.class, e -> e.dataPackRegistry(RegionType.REGISTRY, RegionType.CODEC));
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, e -> buildAll(e.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, e -> MAPS.clear());
        RegionCommands.register();
    }

    private static void buildAll(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            FloorConfig c = Floors.of(level);
            if (c != null && c.regions().isPresent()) of(level);
        }
    }

    /** The level's map: empty if it isn't a floor with regions. Built on first use. */
    public static Built of(ServerLevel level) {
        Built b = MAPS.get(level.dimension());
        if (b != null) return b;
        synchronized (MAPS) {
            b = MAPS.get(level.dimension());
            if (b == null) {
                b = build(level);
                MAPS.put(level.dimension(), b);
            }
        }
        return b;
    }

    /** A fresh build of the level's map, not kept (the determinism check compares it with the kept one). */
    public static Built rebuild(ServerLevel level) {
        return build(level);
    }

    private static Built build(ServerLevel level) {
        FloorConfig config = Floors.of(level);
        AtlasCore core = CoreHandle.coreOf(level);
        if (config == null || core == null || config.regions().isEmpty()) return NONE;
        FloorRegions fr = config.regions().get();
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
        RegionsSpec spec = new RegionsSpec(guaranteed, fill, fr.density(), fr.maxDepth(), fr.spacing(), defs);

        BiomeSource source = level.getChunkSource().getGenerator().getBiomeSource();
        Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
        RegionPlacer.Probe probe = (x, z) -> {
            ColumnSample col = core.column(x, z);
            boolean wet = !Double.isNaN(col.water()) && col.water() > col.height() + 0.3 || col.isOcean();
            Holder<Biome> h = source.getNoiseBiome(x >> 2, col.surfaceY() >> 2, z >> 2, sampler);
            return new RegionPlacer.Sample(col.height(), wet, biomes.getId(h.value()), 0);
        };
        long seed = core.seed() ^ FloorConfig.salt(level.dimension().location().toString());
        long t0 = System.nanoTime();
        RegionMap map = RegionPlacer.build(core.floor(), spec, seed, probe);
        Map<String, Integer> counts = new java.util.TreeMap<>();
        for (com.seaweed.grandatlas.core.region.Region r : map.regions()) counts.merge(r.def().id(), 1, Integer::sum);
        GrandAtlas.LOG.info("Grand Atlas regions for {}: {} regions, {} sockets in {} ms ({})", level.dimension().location(), map.regions().size(),
                map.sockets().size(), (System.nanoTime() - t0) / 1_000_000, counts);
        for (String note : map.notes()) GrandAtlas.LOG.warn("Grand Atlas regions for {}: {}", level.dimension().location(), note);
        List<com.seaweed.grandatlas.api.RegionInfo> infos = new ArrayList<>();
        for (com.seaweed.grandatlas.core.region.Region r : map.regions()) {
            double reach = r.reach();
            infos.add(new com.seaweed.grandatlas.api.RegionInfo(r.index(), ResourceLocation.parse(r.def().id()), r.depth(), r.parent(),
                    r.x(), r.z(), 2 * r.a(), 2 * r.b(), r.angle(), (int) Math.floor(r.x() - reach), (int) Math.floor(r.z() - reach),
                    (int) Math.ceil(r.x() + reach), (int) Math.ceil(r.z() + reach), r.nameSeed(), r.closest()));
        }
        List<com.seaweed.grandatlas.api.RegionSocket> sockets = new ArrayList<>();
        for (RegionMap.Socket s : map.sockets()) {
            int x = (int) Math.floor(s.x()), z = (int) Math.floor(s.z());
            sockets.add(new com.seaweed.grandatlas.api.RegionSocket(s.name(), s.on(),
                    new net.minecraft.core.BlockPos(x, core.column(x, z).surfaceY() + 1, z), s.region()));
        }
        return new Built(map, Map.copyOf(byId), List.copyOf(infos), List.copyOf(sockets));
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
        return new RegionDef(id, RegionType.lo(t.size(), 64), RegionType.hi(t.size(), 64), RegionType.lo(t.aspect(), 0.5),
                RegionType.hi(t.aspect(), 0.9), land, overlap, children, sockets, t.reserve(), t.onPad());
    }

    /** The map's level, for code that only has the dimension (null if it isn't loaded). */
    static @Nullable ServerLevel level(MinecraftServer server, ResourceKey<Level> dim) {
        return server.getLevel(dim);
    }
}
