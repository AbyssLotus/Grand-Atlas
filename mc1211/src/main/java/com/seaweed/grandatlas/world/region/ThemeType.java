package com.seaweed.grandatlas.world.region;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.core.theme.ThemeDef;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * A theme as a datapack file, {@code data/<ns>/grandatlas/theme/<path>.json} (docs/THEMES.md): the datapack
 * registry {@code grandatlas:theme}. A world turns themes on by listing them in its {@code regions} block.
 *
 * <pre>{@code
 * {
 *   "size": [3000, 6000], "aspect": [0.55, 0.9],
 *   "climate": { "temperature": [-1, -0.1], "humidity": [-1, 1] },
 *   "steer": { "temperature": -0.72, "strength": 0.9 },
 *   "weight": 1, "region_density": 1.5
 * }
 * }</pre>
 */
public record ThemeType(List<Double> size, List<Double> aspect, Climate climate, Steer steer, double weight, double regionDensity) {

    public static final ResourceKey<Registry<ThemeType>> REGISTRY =
            ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "theme"));

    /** The world's own climate a theme settles in (at its centre, before any theme). */
    public record Climate(List<Double> temperature, List<Double> humidity) {
        public static final Climate ANY = new Climate(List.of(-1.0, 1.0), List.of(-1.0, 1.0));
        public static final Codec<Climate> CODEC = RecordCodecBuilder.create(i -> i.group(
                RegionType.RANGE.optionalFieldOf("temperature", List.of(-1.0, 1.0)).forGetter(Climate::temperature),
                RegionType.RANGE.optionalFieldOf("humidity", List.of(-1.0, 1.0)).forGetter(Climate::humidity)
        ).apply(i, Climate::new));
    }

    /** The climate a theme draws its land toward, and how hard (at its heart; it fades out to its rim). */
    public record Steer(Optional<Double> temperature, Optional<Double> humidity, double strength) {
        public static final Steer NONE = new Steer(Optional.empty(), Optional.empty(), 0);
        public static final Codec<Steer> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.doubleRange(-1, 1).optionalFieldOf("temperature").forGetter(Steer::temperature),
                Codec.doubleRange(-1, 1).optionalFieldOf("humidity").forGetter(Steer::humidity),
                Codec.doubleRange(0, 1).optionalFieldOf("strength", 0.85).forGetter(Steer::strength)
        ).apply(i, Steer::new));
    }

    public static final Codec<ThemeType> CODEC = RecordCodecBuilder.create(i -> i.group(
            RegionType.RANGE.optionalFieldOf("size", List.of(3000.0, 6000.0)).forGetter(ThemeType::size),
            RegionType.RANGE.optionalFieldOf("aspect", List.of(0.55, 0.9)).forGetter(ThemeType::aspect),
            Climate.CODEC.optionalFieldOf("climate", Climate.ANY).forGetter(ThemeType::climate),
            Steer.CODEC.optionalFieldOf("steer", Steer.NONE).forGetter(ThemeType::steer),
            Codec.doubleRange(0, 100).optionalFieldOf("weight", 1.0).forGetter(ThemeType::weight),
            Codec.doubleRange(0, 4).optionalFieldOf("region_density", 1.0).forGetter(ThemeType::regionDensity)
    ).apply(i, ThemeType::new));

    /** The core's definition. */
    public ThemeDef def(String id) {
        return new ThemeDef(id, RegionType.lo(size, 3000), RegionType.hi(size, 6000), RegionType.lo(aspect, 0.55), RegionType.hi(aspect, 0.9),
                RegionType.lo(climate.temperature(), -1), RegionType.hi(climate.temperature(), 1),
                RegionType.lo(climate.humidity(), -1), RegionType.hi(climate.humidity(), 1),
                steer.temperature().orElse(Double.NaN), steer.humidity().orElse(Double.NaN), steer.strength(), weight, regionDensity);
    }
}
