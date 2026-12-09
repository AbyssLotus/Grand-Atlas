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
 * @param themes     the large themes laid over the world (docs/THEMES.md); none if absent
 */
public record FloorRegions(List<Count> guaranteed, List<Weighted> fill, double density, int maxDepth, double spacing,
                           java.util.Optional<Themes> themes) {
    public FloorRegions {
        guaranteed = List.copyOf(guaranteed);
        fill = List.copyOf(fill);
    }

    /** Without themes. */
    public FloorRegions(List<Count> guaranteed, List<Weighted> fill, double density, int maxDepth, double spacing) {
        this(guaranteed, fill, density, maxDepth, spacing, java.util.Optional.empty());
    }

    /**
     * The themes a world uses (docs/THEMES.md): theme types ({@code data/<ns>/grandatlas/theme/}), one of
     * which may settle in each {@code cell}-block square, with {@code chance}, where it suits the climate;
     * and the storybook realms over them ({@link Realms}), if any.
     */
    public record Themes(List<ResourceLocation> list, double cell, double chance, java.util.Optional<Realms> realms) {
        public Themes {
            list = List.copyOf(list);
        }

        /** Without realms. */
        public Themes(List<ResourceLocation> list, double cell, double chance) {
            this(list, cell, chance, java.util.Optional.empty());
        }

        public static final Codec<Themes> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.listOf().optionalFieldOf("list", List.of()).forGetter(Themes::list),
                Codec.doubleRange(1024, 65536).optionalFieldOf("cell", 5000.0).forGetter(Themes::cell),
                Codec.doubleRange(0, 1).optionalFieldOf("chance", 0.85).forGetter(Themes::chance),
                Realms.CODEC.optionalFieldOf("realms").forGetter(Themes::realms)
        ).apply(i, Themes::new));
    }

    /**
     * The storybook realms a world uses (docs/THEMES.md, T2): realm types ({@code data/<ns>/grandatlas/realm/}),
     * one of which may settle in each {@code cell}-block square (widened to hold the largest), with
     * {@code chance}; {@code flagship_share} of them are flagships.
     */
    public record Realms(List<ResourceLocation> list, double cell, double chance, double flagshipShare) {
        public Realms {
            list = List.copyOf(list);
        }

        public static final Codec<Realms> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.listOf().fieldOf("list").forGetter(Realms::list),
                Codec.doubleRange(4096, 131072).optionalFieldOf("cell", 16000.0).forGetter(Realms::cell),
                Codec.doubleRange(0, 1).optionalFieldOf("chance", 0.85).forGetter(Realms::chance),
                Codec.doubleRange(0, 1).optionalFieldOf("flagship_share", 0.22).forGetter(Realms::flagshipShare)
        ).apply(i, Realms::new));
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
            Codec.doubleRange(0, 1024).optionalFieldOf("spacing", 48.0).forGetter(FloorRegions::spacing),
            Themes.CODEC.optionalFieldOf("themes").forGetter(FloorRegions::themes)
    ).apply(i, FloorRegions::new));

    /** Just guarantees and fill, with the default density (0.35), depth (4) and spacing (48). */
    public static FloorRegions of(List<Count> guaranteed, List<Weighted> fill) {
        return new FloorRegions(guaranteed, fill, 0.35, 4, 48);
    }
}
