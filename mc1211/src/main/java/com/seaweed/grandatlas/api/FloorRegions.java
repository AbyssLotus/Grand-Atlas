package com.seaweed.grandatlas.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * A floor's regions (docs/REGIONS_PLAN.md, REG-31): the region types that must appear, a weighted list
 * that fills the rest of the land up to a density, how deep children may nest and how far apart
 * siblings keep. The types themselves are datapack files, {@code data/<ns>/grandatlas/region/<path>.json}.
 *
 * <pre>{@code
 * "regions": {
 *   "guaranteed": [ { "region": "floorbound:canyon", "count": 1 }, { "region": "floorbound:mine", "count": 2 } ],
 *   "fill": [ { "region": "floorbound:grove_hollow", "weight": 3 }, { "region": "floorbound:ruin_field", "weight": 2 } ],
 *   "density": 0.35
 * }
 * }</pre>
 *
 * @param guaranteed placed first, largest first; if no land fits one, the closest fit is used (the log says so)
 * @param fill       weighted types for the rest of the land
 * @param density    share of the land the top-level regions cover before the fill stops (0 to 1)
 * @param maxDepth   deepest nesting of children (the top level is 0)
 * @param spacing    blocks kept between sibling regions
 */
public record FloorRegions(List<Count> guaranteed, List<Weighted> fill, double density, int maxDepth, double spacing) {
    public FloorRegions {
        guaranteed = List.copyOf(guaranteed);
        fill = List.copyOf(fill);
    }

    public record Count(ResourceLocation region, int count) {
        public static final Codec<Count> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("region").forGetter(Count::region),
                Codec.INT.optionalFieldOf("count", 1).forGetter(Count::count)
        ).apply(i, Count::new));
    }

    public record Weighted(ResourceLocation region, double weight) {
        public static final Codec<Weighted> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("region").forGetter(Weighted::region),
                Codec.DOUBLE.optionalFieldOf("weight", 1.0).forGetter(Weighted::weight)
        ).apply(i, Weighted::new));
    }

    public static final Codec<FloorRegions> CODEC = RecordCodecBuilder.create(i -> i.group(
            Count.CODEC.listOf().optionalFieldOf("guaranteed", List.of()).forGetter(FloorRegions::guaranteed),
            Weighted.CODEC.listOf().optionalFieldOf("fill", List.of()).forGetter(FloorRegions::fill),
            Codec.doubleRange(0, 1).optionalFieldOf("density", 0.35).forGetter(FloorRegions::density),
            Codec.intRange(0, 16).optionalFieldOf("max_depth", 4).forGetter(FloorRegions::maxDepth),
            Codec.doubleRange(0, 1024).optionalFieldOf("spacing", 48.0).forGetter(FloorRegions::spacing)
    ).apply(i, FloorRegions::new));

    /** Just guarantees and fill, with the default density (0.35), depth (4) and spacing (48). */
    public static FloorRegions of(List<Count> guaranteed, List<Weighted> fill) {
        return new FloorRegions(guaranteed, fill, 0.35, 4, 48);
    }
}
