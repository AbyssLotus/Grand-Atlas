package com.seaweed.grandatlas.world.region;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.seaweed.grandatlas.GrandAtlas;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * A region type as a datapack file, {@code data/<ns>/grandatlas/region/<path>.json} (docs/REGIONS_PLAN.md):
 * the datapack registry {@code grandatlas:region}, loaded with the world so it is there before any
 * region map is built. Phase R1 reads the fields below; the shaping and dressing fields of later phases
 * ({@code biome}, {@code carvers}, {@code lining}, {@code details}) may already be written and are
 * ignored until then.
 *
 * <pre>{@code
 * {
 *   "size": [120, 240], "aspect": [0.35, 0.6],
 *   "land": { "biomes": ["#minecraft:is_badlands", "minecraft:savanna"], "min_height": 70, "water": "avoid", "slope": [0, 0.8] },
 *   "overlap": "none",
 *   "children": [ { "region": "floorbound:cave", "count": [1, 1] }, { "region": "floorbound:small_inlet", "chance": 0.5 } ],
 *   "sockets": [ { "name": "dungeon_entrance", "on": "cave_wall" } ],
 *   "reserve": false
 * }
 * }</pre>
 */
public record RegionType(List<Double> size, List<Double> aspect, Land land, String overlap, List<Child> children,
                         List<Socket> sockets, boolean reserve, int onPad, List<com.google.gson.JsonElement> dressing, double clear,
                         java.util.Map<ResourceLocation, Double> themes, boolean themeOnly) {

    public static final ResourceKey<Registry<RegionType>> REGISTRY =
            ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "region"));

    /** A number, or [min, max]. */
    static final Codec<List<Double>> RANGE = Codec.either(Codec.DOUBLE, Codec.DOUBLE.listOf(1, 2))
            .xmap(e -> e.map(List::of, l -> l), l -> l.size() == 1 ? Either.left(l.get(0)) : Either.right(l));
    /** A whole number, or [min, max]. */
    static final Codec<List<Integer>> COUNT = Codec.either(Codec.INT, Codec.INT.listOf(1, 2))
            .xmap(e -> e.map(List::of, l -> l), l -> l.size() == 1 ? Either.left(l.get(0)) : Either.right(l));

    public record Land(List<String> biomes, Optional<Double> minHeight, Optional<Double> maxHeight, String water, List<Double> slope) {
        public static final Land ANY = new Land(List.of(), Optional.empty(), Optional.empty(), "any", List.of());
        public static final Codec<Land> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.listOf().optionalFieldOf("biomes", List.of()).forGetter(Land::biomes),
                Codec.DOUBLE.optionalFieldOf("min_height").forGetter(Land::minHeight),
                Codec.DOUBLE.optionalFieldOf("max_height").forGetter(Land::maxHeight),
                Codec.STRING.optionalFieldOf("water", "any").forGetter(Land::water),
                RANGE.optionalFieldOf("slope", List.of()).forGetter(Land::slope)
        ).apply(i, Land::new));
    }

    public record Child(ResourceLocation region, List<Integer> count, double chance) {
        public static final Codec<Child> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("region").forGetter(Child::region),
                COUNT.optionalFieldOf("count", List.of(1)).forGetter(Child::count),
                Codec.DOUBLE.optionalFieldOf("chance", 1.0).forGetter(Child::chance)
        ).apply(i, Child::new));
    }

    public record Socket(String name, String on, int count) {
        public static final Codec<Socket> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Socket::name),
                Codec.STRING.optionalFieldOf("on", "surface").forGetter(Socket::on),
                Codec.INT.optionalFieldOf("count", 1).forGetter(Socket::count)
        ).apply(i, Socket::new));
    }

    public static final Codec<RegionType> CODEC = RecordCodecBuilder.create(i -> i.group(
            RANGE.fieldOf("size").forGetter(RegionType::size),
            RANGE.optionalFieldOf("aspect", List.of(0.5, 0.9)).forGetter(RegionType::aspect),
            Land.CODEC.optionalFieldOf("land", Land.ANY).forGetter(RegionType::land),
            Codec.STRING.optionalFieldOf("overlap", "none").forGetter(RegionType::overlap),
            Child.CODEC.listOf().optionalFieldOf("children", List.of()).forGetter(RegionType::children),
            Socket.CODEC.listOf().optionalFieldOf("sockets", List.of()).forGetter(RegionType::sockets),
            Codec.BOOL.optionalFieldOf("reserve", false).forGetter(RegionType::reserve),
            Codec.INT.optionalFieldOf("on_pad", -1).forGetter(RegionType::onPad),
            // The pieces that dress it (world/region/dress, docs/REGIONS.md), each read by its piece type.
            net.minecraft.util.ExtraCodecs.JSON.listOf().optionalFieldOf("dressing", List.of()).forGetter(RegionType::dressing),
            // Trees and huge mushrooms keep out to this many times its footprint (0 none, 1 the footprint, 1.8
            // a ring past it, so the canopies of trees round it don't close over the middle).
            Codec.doubleRange(0, 3).optionalFieldOf("clear", 0.0).forGetter(RegionType::clear),
            // How much more or less often it fills land inside each theme (docs/THEMES.md), and whether it
            // appears only inside the themes it names.
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.doubleRange(0, 100)).optionalFieldOf("themes", java.util.Map.of()).forGetter(RegionType::themes),
            Codec.BOOL.optionalFieldOf("theme_only", false).forGetter(RegionType::themeOnly)
    ).apply(i, RegionType::new));

    static double lo(List<Double> range, double fallback) {
        return range.isEmpty() ? fallback : range.get(0);
    }

    static double hi(List<Double> range, double fallback) {
        return range.isEmpty() ? fallback : range.get(range.size() - 1);
    }
}
