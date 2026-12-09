package com.seaweed.grandatlas.world;

import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.api.FloorConfig;
import com.seaweed.grandatlas.api.FloorPad;
import com.seaweed.grandatlas.api.FloorShape;
import com.seaweed.grandatlas.core.FloorSpec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;

/**
 * Floors (docs/FLOOR_API.md): which dimension is which floor, and the floor configs of the public API
 * ({@code api/}) turned into the core's {@link FloorSpec}. A floor registered in code for a dimension
 * wins over the {@code floor} in that dimension's biome source.
 */
public final class Floors {
    private Floors() {}

    /** Floors registered in code ({@code GrandAtlasFloors.register}), by dimension. */
    private static final Map<ResourceKey<Level>, FloorConfig> REGISTERED = new ConcurrentHashMap<>();
    /** The floor in effect for each dimension the running server built (null values never stored). */
    private static final Map<ResourceKey<Level>, FloorConfig> IN_EFFECT = new ConcurrentHashMap<>();

    public static void register(ResourceKey<Level> dimension, FloorConfig config) {
        FloorConfig had = REGISTERED.put(dimension, config);
        if (had != null && !had.equals(config)) GrandAtlas.LOG.warn("Grand Atlas: the floor for {} was registered twice; the later one wins", dimension.location());
    }

    /**
     * As a dimension's random state is about to be built ({@code mixin/ChunkMapMixin}): the floor it is,
     * if any, as the core's spec. A floor from code is handed to the biome source too, for its theme.
     */
    public static @Nullable FloorSpec prepare(ServerLevel level, ChunkGenerator generator) {
        ResourceKey<Level> dimension = level.dimension();
        AtlasBiomeSource source = AtlasBiomeSource.unwrap(generator.getBiomeSource());
        if (source == null) {
            IN_EFFECT.remove(dimension);
            return null;
        }
        FloorConfig config = REGISTERED.get(dimension);
        if (config != null) {
            source.useFloor(config);
        } else {
            config = source.floor().orElse(null);
        }
        if (config == null) {
            IN_EFFECT.remove(dimension);
            // An ordinary world: its themes, if its regions block lists any and regions are on (docs/THEMES.md).
            if (!com.seaweed.grandatlas.GrandAtlasConfig.regionsEnabled()) return null;
            com.seaweed.grandatlas.core.theme.ThemeSpec themes = themes(level, source.regions().orElse(null));
            return themes.isEmpty() ? null : FloorSpec.NONE.withThemes(themes);
        }
        IN_EFFECT.put(dimension, config);
        source.bindTheme(level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME));
        FloorSpec spec = spec(config).withThemes(themes(level, config.regions().orElse(null)));
        GrandAtlas.LOG.info("Grand Atlas: {} is a floor ({})", dimension.location(), describe(config));
        return spec.isNone() ? null : spec;
    }

    /** A regions block's themes, as the core's spec, from the theme types loaded with the world. */
    static com.seaweed.grandatlas.core.theme.ThemeSpec themes(ServerLevel level, @Nullable com.seaweed.grandatlas.api.FloorRegions regions) {
        if (regions == null || regions.themes().isEmpty()) return com.seaweed.grandatlas.core.theme.ThemeSpec.NONE;
        var block = regions.themes().get();
        var registry = level.registryAccess().registryOrThrow(com.seaweed.grandatlas.world.region.ThemeType.REGISTRY);
        List<com.seaweed.grandatlas.core.theme.ThemeDef> defs = new ArrayList<>();
        for (net.minecraft.resources.ResourceLocation id : block.list()) {
            var t = registry.get(id);
            if (t == null) GrandAtlas.LOG.warn("Grand Atlas themes for {}: no theme type {}", level.dimension().location(), id);
            else defs.add(t.def(id.toString()));
        }
        var realms = com.seaweed.grandatlas.core.theme.RealmSpec.NONE;
        if (block.realms().isPresent()) {
            var rb = block.realms().get();
            var realmTypes = level.registryAccess().registryOrThrow(com.seaweed.grandatlas.world.region.RealmType.REGISTRY);
            List<com.seaweed.grandatlas.core.theme.RealmDef> rdefs = new ArrayList<>();
            for (net.minecraft.resources.ResourceLocation id : rb.list()) {
                var t = realmTypes.get(id);
                if (t == null) GrandAtlas.LOG.warn("Grand Atlas realms for {}: no realm type {}", level.dimension().location(), id);
                else rdefs.add(t.def(id.toString()));
            }
            realms = new com.seaweed.grandatlas.core.theme.RealmSpec(rdefs, rb.cell(), rb.chance(), rb.flagshipShare());
            if (!realms.isEmpty()) GrandAtlas.LOG.info("Grand Atlas realms for {}: {} (one per {}-block square, chance {}, flagships {})",
                    level.dimension().location(), rdefs.stream().map(com.seaweed.grandatlas.core.theme.RealmDef::id).toList(),
                    (int) realms.cell(), realms.chance(), realms.flagshipShare());
        }
        var spec = new com.seaweed.grandatlas.core.theme.ThemeSpec(defs, block.cell(), block.chance()).withRealms(realms);
        if (!defs.isEmpty()) GrandAtlas.LOG.info("Grand Atlas themes for {}: {} (one per {}-block square, chance {})", level.dimension().location(),
                defs.stream().map(com.seaweed.grandatlas.core.theme.ThemeDef::id).toList(), (int) block.cell(), block.chance());
        return spec;
    }

    /** The floor in effect for a level, if it is one. */
    public static @Nullable FloorConfig of(ServerLevel level) {
        return IN_EFFECT.get(level.dimension());
    }

    /** The core's spec for a floor config. */
    public static FloorSpec spec(FloorConfig c) {
        List<FloorSpec.Pad> pads = new ArrayList<>();
        for (FloorPad p : c.pads()) {
            pads.add(new FloorSpec.Pad(p.x() + 0.5, p.z() + 0.5, p.radius(), p.y().map(y -> (double) y).orElse(Double.NaN), p.blend()));
        }
        Set<String> exclude = new HashSet<>(c.theme().exclude());
        FloorShape s = c.shape().orElse(null);
        return new FloorSpec(c.salt().isPresent(), c.salt().orElse(0L), s != null,
                s == null ? 0 : s.centerX(), s == null ? 0 : s.centerZ(), s == null ? 0 : s.radius(),
                s == null ? 0 : s.falloff(), s == null ? 0 : s.rimY(), s == null ? 0 : s.undersideDepth(),
                s == null ? Double.NaN : s.undersideWidth().orElse(Double.NaN),
                pads, exclude, c.theme().oceans());
    }

    private static String describe(FloorConfig c) {
        StringBuilder b = new StringBuilder();
        b.append(c.salt().isPresent() ? "salted" : "unsalted");
        c.shape().ifPresent(s -> b.append(String.format(", disc r %.0f at %.0f %.0f", s.radius(), s.centerX(), s.centerZ())));
        if (c.theme().limitsBiomes()) b.append(", ").append(c.theme().biomes().size()).append(" biome entries");
        if (!c.theme().exclude().isEmpty()) b.append(", excludes ").append(c.theme().exclude());
        if (!c.theme().oceans()) b.append(", no oceans");
        if (!c.pads().isEmpty()) b.append(", ").append(c.pads().size()).append(" pads");
        return b.toString();
    }

    /** Drops what the stopped server built (registrations from code stay). */
    public static void release() {
        IN_EFFECT.clear();
    }
}
