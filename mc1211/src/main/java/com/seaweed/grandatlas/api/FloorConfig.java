package com.seaweed.grandatlas.api;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Everything a dimension asks of Grand Atlas beyond the world seed: a seed salt, a bounded shape, a
 * theme and landmark pads (docs/FLOOR_API.md). Given in a dimension's JSON as the {@code floor} of its
 * {@code grandatlas:atlas} biome source, or in code with {@link GrandAtlasFloors#register}.
 *
 * <pre>{@code
 * "floor": {
 *   "salt": "floor_2",
 *   "shape": {"type": "disc", "radius": 2000},
 *   "theme": {"biomes": ["#minecraft:is_forest", "minecraft:plains"], "oceans": false},
 *   "pads": [{"x": 0, "z": 0, "radius": 48}]
 * }
 * }</pre>
 *
 * @param salt  mixed into the terrain seed, so two dimensions of one world differ; empty gives the world
 *              seed's own terrain. A number is used as it is, a string by its {@link #salt(String) hash}.
 * @param shape the bounded disc, or empty for an endless world
 * @param theme biomes and landforms allowed
 * @param pads  level ground kept for landmarks
 * @param regions the floor's regions (docs/REGIONS_PLAN.md), or empty for none
 */
public record FloorConfig(Optional<Long> salt, Optional<FloorShape> shape, FloorTheme theme, List<FloorPad> pads,
                          Optional<FloorRegions> regions) {
    public FloorConfig {
        pads = List.copyOf(pads);
    }

    /** A floor without regions (the 1.1 form, kept so code written against it still builds). */
    public FloorConfig(Optional<Long> salt, Optional<FloorShape> shape, FloorTheme theme, List<FloorPad> pads) {
        this(salt, shape, theme, pads, Optional.empty());
    }

    /** A number as it is, a string by its hash. */
    private static final Codec<Long> SALT = Codec.either(Codec.LONG, Codec.STRING)
            .xmap(e -> e.map(l -> l, FloorConfig::salt), Either::left);

    public static final Codec<FloorConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
            SALT.optionalFieldOf("salt").forGetter(FloorConfig::salt),
            FloorShape.CODEC.optionalFieldOf("shape").forGetter(FloorConfig::shape),
            FloorTheme.CODEC.optionalFieldOf("theme", FloorTheme.ANY).forGetter(FloorConfig::theme),
            FloorPad.CODEC.listOf().optionalFieldOf("pads", List.of()).forGetter(FloorConfig::pads),
            FloorRegions.CODEC.optionalFieldOf("regions").forGetter(FloorConfig::regions)
    ).apply(i, FloorConfig::new));

    /**
     * A string salt as the number used: a 64-bit FNV-1a hash of its UTF-8 bytes, the same on every
     * machine and every run.
     */
    public static long salt(String salt) {
        long h = 0xCBF29CE484222325L;
        for (byte b : salt.getBytes(StandardCharsets.UTF_8)) {
            h ^= b & 0xFF;
            h *= 0x100000001B3L;
        }
        return h;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Builds a floor config in code (for {@link GrandAtlasFloors#register}). */
    public static final class Builder {
        private Optional<Long> salt = Optional.empty();
        private Optional<FloorShape> shape = Optional.empty();
        private FloorTheme theme = FloorTheme.ANY;
        private final List<FloorPad> pads = new ArrayList<>();
        private Optional<FloorRegions> regions = Optional.empty();

        private Builder() {}

        public Builder salt(long salt) {
            this.salt = Optional.of(salt);
            return this;
        }

        public Builder salt(String salt) {
            return salt(FloorConfig.salt(salt));
        }

        public Builder shape(FloorShape shape) {
            this.shape = Optional.of(shape);
            return this;
        }

        /** A disc with the default rim and underside. */
        public Builder disc(double centerX, double centerZ, double radius) {
            return shape(FloorShape.disc(centerX, centerZ, radius));
        }

        public Builder theme(FloorTheme theme) {
            this.theme = theme;
            return this;
        }

        public Builder pad(FloorPad pad) {
            pads.add(pad);
            return this;
        }

        /** The floor's regions (docs/REGIONS_PLAN.md). */
        public Builder regions(FloorRegions regions) {
            this.regions = Optional.of(regions);
            return this;
        }

        public FloorConfig build() {
            return new FloorConfig(salt, shape, theme, pads, regions);
        }
    }
}
