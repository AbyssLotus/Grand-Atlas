package com.seaweed.grandatlas.core.region;

import java.util.List;
import java.util.Map;

/**
 * What a dimension asks of its region map (docs/REGIONS_PLAN.md): regions that must appear, a weighted
 * list that fills the rest of the land up to a density, how deep children may nest, how far apart
 * siblings keep, and the region types those name.
 *
 * @param guaranteed regions that always appear, placed first
 * @param fill       weighted region types for the rest of the land
 * @param density    share of the land the top-level regions cover before filling stops (0..1)
 * @param maxDepth   deepest nesting of children (top level is depth 0)
 * @param spacing    blocks kept between sibling regions' footprints
 * @param defs       the region types, by id
 */
public record RegionsSpec(List<Count> guaranteed, List<Weighted> fill, double density, int maxDepth, double spacing,
                          Map<String, RegionDef> defs) {

    public RegionsSpec {
        guaranteed = List.copyOf(guaranteed);
        fill = List.copyOf(fill);
        defs = Map.copyOf(defs);
    }

    /** A guaranteed region: {@code count} of type {@code region}. */
    public record Count(String region, int count) {}

    /** A fill entry. */
    public record Weighted(String region, double weight) {}

    public static final int DEFAULT_MAX_DEPTH = 4;
    public static final double DEFAULT_SPACING = 48;

    /** True when there is nothing to place. */
    public boolean isEmpty() {
        return guaranteed.isEmpty() && fill.isEmpty();
    }
}
