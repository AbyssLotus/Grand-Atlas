package com.seaweed.grandatlas.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;

/**
 * What may appear on a floor.
 *
 * <p><b>Biomes.</b> {@code biomes} lists the biomes allowed, by id ({@code "minecraft:plains"}) or tag
 * ({@code "#minecraft:is_forest"}); empty allows every biome. A biome Grand Atlas would place that
 * isn't allowed becomes {@code replace}'s choice for it if there is one, else the allowed biome
 * nearest it in climate (temperature and rainfall), keeping water to water, land to land and caves to
 * caves where it can. With {@code keep_underground} the cave biomes are left as they are.
 *
 * <p><b>Landforms.</b> {@code exclude} leaves terrain out by id: any landform ({@code ordinary_lowlands},
 * {@code megarange}, {@code volcanic_wastes}, {@code dune_sea}, ...), any macro ({@code great_plateau},
 * {@code crater}, {@code sky_pillar}, ...), and {@code volcanic_chain}, {@code sky_isles},
 * {@code set_pieces} and {@code mega_caverns}. {@code oceans: false} makes the whole floor land: no
 * sea, no coasts. See docs/FLOOR_API.md for the full list of ids.
 *
 * <p>JSON (all optional):
 * <pre>{@code
 * "theme": {"biomes": ["minecraft:plains", "#minecraft:is_forest"], "replace": {"minecraft:river": "minecraft:plains"},
 *           "exclude": ["volcanic_wastes", "volcanic_chain"], "oceans": false, "keep_underground": false}
 * }</pre>
 */
public record FloorTheme(List<String> biomes, Map<String, String> replace, List<String> exclude, boolean oceans,
                         boolean keepUnderground) {
    public FloorTheme {
        biomes = List.copyOf(biomes);
        replace = Map.copyOf(replace);
        exclude = List.copyOf(exclude);
    }

    /** Everything allowed: an ordinary Grand Atlas world's variety. */
    public static final FloorTheme ANY = new FloorTheme(List.of(), Map.of(), List.of(), true, false);

    public static final Codec<FloorTheme> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().optionalFieldOf("biomes", List.of()).forGetter(FloorTheme::biomes),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("replace", Map.of()).forGetter(FloorTheme::replace),
            Codec.STRING.listOf().optionalFieldOf("exclude", List.of()).forGetter(FloorTheme::exclude),
            Codec.BOOL.optionalFieldOf("oceans", true).forGetter(FloorTheme::oceans),
            Codec.BOOL.optionalFieldOf("keep_underground", false).forGetter(FloorTheme::keepUnderground)
    ).apply(i, FloorTheme::new));

    /** True if the biomes are limited at all. */
    public boolean limitsBiomes() {
        return !biomes.isEmpty();
    }
}
