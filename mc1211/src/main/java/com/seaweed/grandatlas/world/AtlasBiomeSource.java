package com.seaweed.grandatlas.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.api.FloorConfig;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.BiomeKind;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

/**
 * {@code grandatlas:atlas}: biomes come straight from the terrain core, so they always match
 * the landform underneath. The {@code biomes} table maps each {@link BiomeKind} id to a
 * biome. Any kind left out falls back to {@code plains}; leaving the whole table out gives every
 * kind its default biome ({@link BiomeKind#defaultBiome}).
 *
 * <p>An optional {@code floor} makes the dimension a floor (docs/FLOOR_API.md): a seed salt, a
 * bounded disc, a theme and pads. The shape, salt, pads and landforms go to the terrain core
 * ({@code mixin/ChunkMapMixin}); the theme's biome list is applied here ({@link FloorBiomes}).
 */
public final class AtlasBiomeSource extends BiomeSource {

    /**
     * Grand Atlas's biome source behind {@code source}, or null: the source itself, or the one another mod has
     * wrapped (Lithostitched's {@code lithostitched:injector}, in packs that inject biomes, keeps ours as its
     * delegate). Checking the generator's source by type alone missed every wrapped world: in the Shark pack
     * themes, realms, regions and the biome-mod blend were all silently off (2026-12-09).
     */
    public static @org.jetbrains.annotations.Nullable AtlasBiomeSource unwrap(@org.jetbrains.annotations.Nullable BiomeSource source) {
        for (int depth = 0; source != null && depth < 6; depth++) {
            if (source instanceof AtlasBiomeSource a) return a;
            source = delegateOf(source);
        }
        return null;
    }

    private static final java.util.Map<Class<?>, java.util.Optional<java.util.function.Function<BiomeSource, BiomeSource>>> DELEGATES =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** The source a wrapping biome source hands on to: a no-argument method named like a delegate, else a field holding one. */
    private static @org.jetbrains.annotations.Nullable BiomeSource delegateOf(BiomeSource source) {
        var getter = DELEGATES.computeIfAbsent(source.getClass(), c -> {
            for (String name : new String[] {"rootDelegate", "directDelegate", "delegate", "getDelegate", "parent", "wrapped"}) {
                try {
                    java.lang.reflect.Method m = c.getMethod(name);
                    if (BiomeSource.class.isAssignableFrom(m.getReturnType()) && m.getParameterCount() == 0) {
                        m.setAccessible(true);
                        return java.util.Optional.of(s -> {
                            try {
                                return (BiomeSource) m.invoke(s);
                            } catch (ReflectiveOperationException | RuntimeException e) {
                                return null;
                            }
                        });
                    }
                } catch (NoSuchMethodException | RuntimeException ignored) {
                    // try the next name
                }
            }
            for (Class<?> k = c; k != null && k != BiomeSource.class; k = k.getSuperclass()) {
                for (java.lang.reflect.Field f : k.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || !BiomeSource.class.isAssignableFrom(f.getType())) continue;
                    try {
                        f.setAccessible(true);
                    } catch (RuntimeException e) {
                        continue;
                    }
                    return java.util.Optional.of(s -> {
                        try {
                            return (BiomeSource) f.get(s);
                        } catch (ReflectiveOperationException | RuntimeException e) {
                            return null;
                        }
                    });
                }
            }
            return java.util.Optional.empty();
        });
        return getter.map(g -> g.apply(source)).orElse(null);
    }
    /** Every kind's default biome: the table when a dimension gives none. */
    private static final Map<String, ResourceLocation> DEFAULT_TABLE;

    static {
        Map<String, ResourceLocation> m = new LinkedHashMap<>();
        for (BiomeKind kind : BiomeKind.values()) m.put(kind.id(), ResourceLocation.parse(kind.defaultBiome()));
        DEFAULT_TABLE = java.util.Collections.unmodifiableMap(m);
    }

    // 1.21.1: the table is read as ids and looked up here, not parsed as biomes, so an id that
    // only a backport mod supplies (Pale Garden, Sulfur Caves) can be missing without the whole
    // dimension failing to load. A missing one takes its stand-in below.
    public static final MapCodec<AtlasBiomeSource> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.unboundedMap(Codec.STRING, ResourceLocation.CODEC).optionalFieldOf("biomes", DEFAULT_TABLE).forGetter(s -> s.ids),
            FloorConfig.CODEC.optionalFieldOf("floor").forGetter(s -> s.floor),
            com.seaweed.grandatlas.api.FloorRegions.CODEC.optionalFieldOf("regions").forGetter(s -> s.regions),
            RegistryOps.retrieveGetter(Registries.BIOME)
    ).apply(i, AtlasBiomeSource::new));

    /** What a biome newer than 1.21.1 becomes when no mod supplies it. */
    private static final Map<String, String> STAND_INS = Map.of("pale_garden", "dark_forest", "sulfur_caves", "dripstone_caves");

    private final Map<String, ResourceLocation> ids;
    private final Map<String, Holder<Biome>> table = new java.util.HashMap<>();
    private final EnumMap<BiomeKind, Holder<Biome>> byKind = new EnumMap<>(BiomeKind.class);
    private final Holder<Biome> fallback;
    /** The floor this dimension is, from its JSON (a floor registered in code replaces it: {@link #useFloor}). */
    private Optional<FloorConfig> floor;
    /** The floor's biome theme, or null: everything allowed. */
    private volatile @Nullable FloorBiomes theme;

    /** An ordinary world's regions (docs/REGIONS.md): the {@code regions} beside the biome table; a floor's own come with its config. */
    private final Optional<com.seaweed.grandatlas.api.FloorRegions> regions;

    /** The world's own regions block, if its dimension file has one. */
    public Optional<com.seaweed.grandatlas.api.FloorRegions> regions() {
        return regions;
    }

    public AtlasBiomeSource(Map<String, ResourceLocation> ids, Optional<FloorConfig> floor,
                            Optional<com.seaweed.grandatlas.api.FloorRegions> regions, HolderGetter<Biome> biomes) {
        this.ids = ids;
        this.floor = floor;
        this.regions = regions;
        for (Map.Entry<String, ResourceLocation> e : ids.entrySet()) {
            java.util.Optional<Holder.Reference<Biome>> found = biomes.get(ResourceKey.create(Registries.BIOME, e.getValue()));
            if (found.isEmpty() && STAND_INS.containsKey(e.getKey())) {
                ResourceLocation standIn = ResourceLocation.withDefaultNamespace(STAND_INS.get(e.getKey()));
                found = biomes.get(ResourceKey.create(Registries.BIOME, standIn));
                GrandAtlas.LOG.info("Grand Atlas: no biome '{}' (newer than 1.21.1; Vanilla Backport adds it); using {}", e.getValue(), standIn);
            }
            found.ifPresent(h -> table.put(e.getKey(), h));
        }
        Holder<Biome> plains = table.get(BiomeKind.PLAINS.id());
        this.fallback = plains != null ? plains : table.values().iterator().next();
        for (BiomeKind kind : BiomeKind.values()) {
            Holder<Biome> biome = table.get(kind.id());
            if (biome == null) {
                GrandAtlas.LOG.warn("Grand Atlas biome table has no entry for '{}'; using {}", kind.id(), fallback);
                biome = fallback;
            }
            byKind.put(kind, biome);
        }
        floor.ifPresent(f -> theme = f.theme().limitsBiomes() ? new FloorBiomes(f.theme(), byKind) : null);
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    /** The floor this dimension is, if any (from JSON or code). */
    public Optional<FloorConfig> floor() {
        return floor;
    }

    /** A floor registered in code for this dimension (world/Floors), replacing any from JSON. */
    void useFloor(FloorConfig config) {
        floor = Optional.of(config);
        theme = config.theme().limitsBiomes() ? new FloorBiomes(config.theme(), byKind) : null;
        possible = null;
    }

    /** Works the floor's biome theme out against the server's biomes, as the dimension is built (world/Floors). */
    void bindTheme(net.minecraft.core.Registry<Biome> registry) {
        FloorBiomes t = theme;
        if (t == null) return;
        t.bind(registry, modded.all());
        possible = null;
    }

    /** Other mods' biomes on our land (TerraBlender regions), filled in as the server starts. */
    private volatile ModdedBiomes modded = ModdedBiomes.NONE;
    private volatile java.util.Set<Holder<Biome>> possible;

    /** Reads the biome mods' TerraBlender regions (GrandAtlas, as the server starts, before any chunk). */
    public void harvestModded(net.minecraft.core.Registry<Biome> registry, long seed) {
        modded = ModdedBiomes.harvest(registry, seed);
        possible = null;
    }

    public ModdedBiomes modded() {
        return modded;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        Stream<Holder<Biome>> all = Stream.concat(byKind.values().stream(), modded.all().stream()).distinct();
        FloorBiomes t = theme;
        if (t == null) return all;
        // Only the floor's own biomes (each one placed is mapped into the theme): fewer features to sort.
        return all.map(t::map).distinct();
    }

    /** Rebuilt once the modded biomes are in (the game's own copy is worked out once, maybe earlier). */
    @Override
    public java.util.Set<Holder<Biome>> possibleBiomes() {
        java.util.Set<Holder<Biome>> p = possible;
        if (p == null) {
            java.util.Set<Holder<Biome>> s = new java.util.LinkedHashSet<>();
            collectPossibleBiomes().forEach(s::add);
            possible = p = java.util.Collections.unmodifiableSet(s);
        }
        return p;
    }

    /** The core behind the last sampler asked with: one world's sampler asks millions of times. */
    private volatile Climate.Sampler lastSampler;
    private volatile AtlasCore lastCore;

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ, Climate.Sampler sampler) {
        AtlasCore core = lastCore;
        if (sampler != lastSampler || core == null) {
            AtlasCore found = CoreHandle.coreFrom(sampler);
            core = found != null ? found : CoreHandle.last(); // some callers pass a foreign sampler
            if (core == null) return fallback;
            lastCore = core;
            lastSampler = sampler;
        }
        int x = QuartPos.toBlock(quartX), y = QuartPos.toBlock(quartY), z = QuartPos.toBlock(quartZ);
        BiomeKind kind = core.biomeAt(core.column(x, z), x, y, z);
        FloorBiomes t = theme;
        ModdedBiomes m = modded;
        if (m != ModdedBiomes.NONE) {
            Holder<Biome> other = m.pick(kind, x, z);
            if (other != null) return t == null ? other : t.map(other);
        }
        return t == null ? byKind.get(kind) : t.byKind(kind);
    }
}
