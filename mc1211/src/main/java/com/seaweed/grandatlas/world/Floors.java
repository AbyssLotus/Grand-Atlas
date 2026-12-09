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
            return null;
        }
        IN_EFFECT.put(dimension, config);
        source.bindTheme(level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME));
        FloorSpec spec = spec(config);
        GrandAtlas.LOG.info("Grand Atlas: {} is a floor ({})", dimension.location(), describe(config));
        return spec.isNone() ? null : spec;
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
