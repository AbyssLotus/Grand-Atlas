package com.seaweed.grandatlas.world.region;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.core.theme.RealmDef;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * A storybook realm as a datapack file, {@code data/<ns>/grandatlas/realm/<path>.json} (docs/THEMES.md, T2):
 * the datapack registry {@code grandatlas:realm}. A world turns realms on by listing them in the
 * {@code realms} block of its regions block's {@code themes}.
 *
 * <pre>{@code
 * {
 *   "flagship": false, "size": [3000, 6000], "weight": 1, "rotate": true,
 *   "steer": { "temperature": 0.9, "humidity": -0.9, "strength": 0.95 },
 *   "places": "", "region_density": 1, "terrain": "shape:ring",
 *   "parts": [
 *     { "id": "spire", "angle": 0, "dist": 0, "size": 0.1, "terrain": "shape:spire_knoll",
 *       "landmark": { "id": "black_spire", "radius": 16, "siting": "heart", "hub": true } },
 *     { "id": "gate", "angle": 180, "dist": 0.92, "size": 0.1, "wander": 0.3, "terrain": "shape:pass" }
 *   ]
 * }
 * }</pre>
 *
 * Bearings are compass degrees clockwise from north (no {@code angle}: anywhere); {@code dist} and
 * {@code size} are shares of the realm's radius.
 */
public record RealmType(boolean flagship, List<Double> size, double weight, boolean rotate, ThemeType.Steer steer,
                        String places, double regionDensity, String terrain, List<Part> parts) {

    public static final ResourceKey<Registry<RealmType>> REGISTRY =
            ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "realm"));

    public record Part(String id, Optional<Double> angle, double dist, double size, double wander, int count, boolean required,
                       ThemeType.Steer steer, String places, String terrain, Optional<Landmark> landmark) {
        public static final Codec<Part> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(Part::id),
                Codec.doubleRange(-360, 360).optionalFieldOf("angle").forGetter(Part::angle),
                Codec.doubleRange(0, 2).optionalFieldOf("dist", 0.0).forGetter(Part::dist),
                Codec.doubleRange(0.01, 1).fieldOf("size").forGetter(Part::size),
                Codec.doubleRange(0, 1).optionalFieldOf("wander", 0.0).forGetter(Part::wander),
                Codec.intRange(1, 16).optionalFieldOf("count", 1).forGetter(Part::count),
                Codec.BOOL.optionalFieldOf("required", true).forGetter(Part::required),
                ThemeType.Steer.CODEC.optionalFieldOf("steer", ThemeType.Steer.NONE).forGetter(Part::steer),
                Codec.STRING.optionalFieldOf("places", "").forGetter(Part::places),
                Codec.STRING.optionalFieldOf("terrain", "").forGetter(Part::terrain),
                Landmark.CODEC.optionalFieldOf("landmark").forGetter(Part::landmark)
        ).apply(i, Part::new));

        RealmDef.Part def() {
            return new RealmDef.Part(id, angle.orElse(Double.NaN), dist, size, wander, count, required,
                    steer.temperature().orElse(Double.NaN), steer.humidity().orElse(Double.NaN), steer.strength(), places, terrain,
                    landmark.map(Landmark::def).orElse(null));
        }
    }

    /**
     * A part's landmark site (T2 phase 3): {@code { "id": "temple", "radius": 26, "siting": "high" }}, with
     * {@code "sight": false} to leave it out of the sightlines and {@code "hub": true} for the one the others
     * look to. Sitings: heart, high, low, front (docs/THEMES.md).
     */
    public record Landmark(String id, double radius, String siting, boolean sight, boolean hub) {
        public static final Codec<Landmark> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(Landmark::id),
                Codec.doubleRange(4, 160).optionalFieldOf("radius", 24.0).forGetter(Landmark::radius),
                Codec.STRING.validate(v -> java.util.Set.of("heart", "high", "low", "front").contains(v)
                                ? com.mojang.serialization.DataResult.success(v)
                                : com.mojang.serialization.DataResult.error(() -> "unknown landmark siting " + v + " (heart, high, low, front)"))
                        .optionalFieldOf("siting", "high").forGetter(Landmark::siting),
                Codec.BOOL.optionalFieldOf("sight", true).forGetter(Landmark::sight),
                Codec.BOOL.optionalFieldOf("hub", false).forGetter(Landmark::hub)
        ).apply(i, Landmark::new));

        RealmDef.Landmark def() {
            return new RealmDef.Landmark(id, radius, siting, sight, hub);
        }
    }

    public static final Codec<RealmType> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.optionalFieldOf("flagship", false).forGetter(RealmType::flagship),
            RegionType.RANGE.optionalFieldOf("size", List.of(3000.0, 6000.0)).forGetter(RealmType::size),
            Codec.doubleRange(0, 100).optionalFieldOf("weight", 1.0).forGetter(RealmType::weight),
            Codec.BOOL.optionalFieldOf("rotate", true).forGetter(RealmType::rotate),
            ThemeType.Steer.CODEC.optionalFieldOf("steer", ThemeType.Steer.NONE).forGetter(RealmType::steer),
            Codec.STRING.optionalFieldOf("places", "").forGetter(RealmType::places),
            Codec.doubleRange(0, 4).optionalFieldOf("region_density", 1.0).forGetter(RealmType::regionDensity),
            Codec.STRING.optionalFieldOf("terrain", "").forGetter(RealmType::terrain),
            Part.CODEC.listOf().fieldOf("parts").forGetter(RealmType::parts)
    ).apply(i, RealmType::new));

    /** The core's definition. */
    public RealmDef def(String id) {
        return new RealmDef(id, flagship, RegionType.lo(size, 3000), RegionType.hi(size, 6000), weight, rotate,
                steer.temperature().orElse(Double.NaN), steer.humidity().orElse(Double.NaN), steer.strength(), places, regionDensity,
                parts.stream().map(Part::def).toList(), terrain);
    }
}
