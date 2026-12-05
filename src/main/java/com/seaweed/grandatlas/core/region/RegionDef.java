package com.seaweed.grandatlas.core.region;

import java.util.List;
import java.util.function.IntPredicate;

/**
 * A region type as the terrain core sees it (docs/REGIONS_PLAN.md): how big it is, the land it
 * wants, whether it may overlap others, its children and its sockets. Built by the game side from a
 * datapack file ({@code data/<ns>/grandatlas/region/<path>.json}); biomes arrive already resolved to a
 * test on the probe's biome numbers, so the core never sees Minecraft's registries.
 *
 * @param id       the type's id ({@code ns:path})
 * @param minSize  shortest footprint length, blocks
 * @param maxSize  longest footprint length, blocks
 * @param minAspect narrowest width as a share of the length
 * @param maxAspect widest width as a share of the length
 * @param land     the land it wants
 * @param overlap  whether it may overlap other regions
 * @param children child regions placed inside it
 * @param sockets  named anchor points it exposes
 * @param reserve  true: it only reserves its space and exposes sockets (a socket-only region)
 * @param onPad    the floor pad it sits on, or -1 (it is then placed on that pad, which it may cover)
 * @param themes   how much more (or less) often it fills land inside each theme (docs/THEMES.md), by theme id; 1 if not named
 * @param themeOnly true: it only appears inside the themes it names
 */
public record RegionDef(String id, double minSize, double maxSize, double minAspect, double maxAspect, Land land,
                        Overlap overlap, List<Child> children, List<SocketDef> sockets, boolean reserve, int onPad,
                        java.util.Map<String, Double> themes, boolean themeOnly) {

    /** A type with no theme weights. */
    public RegionDef(String id, double minSize, double maxSize, double minAspect, double maxAspect, Land land,
                     Overlap overlap, List<Child> children, List<SocketDef> sockets, boolean reserve, int onPad) {
        this(id, minSize, maxSize, minAspect, maxAspect, land, overlap, children, sockets, reserve, onPad, java.util.Map.of(), false);
    }

    /** Its fill weight's multiplier inside a theme ({@code null}: outside every theme). */
    public double themeWeight(String theme) {
        if (theme == null) return themeOnly ? 0 : 1;
        Double m = themes.get(theme);
        return m != null ? m : themeOnly ? 0 : 1;
    }

    public RegionDef {
        children = List.copyOf(children);
        sockets = List.copyOf(sockets);
        themes = java.util.Map.copyOf(themes);
        if (maxSize < minSize) maxSize = minSize;
        if (maxAspect < minAspect) maxAspect = minAspect;
    }

    /** May a region of this type overlap others? */
    public enum Overlap {
        /** Never overlaps another region at its own level (its parent holds it, of course). */
        NONE,
        /** Its own children only: as NONE among siblings. Kept apart from NONE for later carvers. */
        CHILDREN,
        /** May overlap anything. */
        ANY
    }

    /**
     * A child region: {@code min..max} of them, each placed with {@code chance} (1 for a plain count).
     */
    public record Child(String region, int min, int max, double chance) {}

    /**
     * A named anchor point ({@code dungeon_entrance}, {@code town_center}), {@code count} of them, on
     * {@code on}: {@code center}, {@code surface} (a level spot), or a carved place such as
     * {@code cave_wall} (until the carvers come, phase R3, those fall back to a level spot).
     */
    public record SocketDef(String name, String on, int count) {}

    /**
     * The land a region wants. Each test is judged at a handful of points over its footprint; the
     * footprint fits where most of them pass.
     *
     * @param biome     takes the probe's biome number at a point
     * @param minHeight lowest ground, NaN for none
     * @param maxHeight highest ground, NaN for none
     * @param water     whether it keeps away from rivers and lakes, wants them, or doesn't mind
     * @param minSlope  gentlest ground (blocks up per block across), 0 for none
     * @param maxSlope  steepest ground, NaN for none
     */
    public record Land(IntPredicate biome, double minHeight, double maxHeight, Water water, double minSlope, double maxSlope) {
        public static final Land ANY = new Land(b -> true, Double.NaN, Double.NaN, Water.ANY, 0, Double.NaN);

        public enum Water { ANY, AVOID, NEAR }

        /** Whether one sampled point passes (water near it is judged by the placer). */
        boolean fits(RegionPlacer.Sample s) {
            if (!biome.test(s.biome())) return false;
            if (!Double.isNaN(minHeight) && s.height() < minHeight) return false;
            if (!Double.isNaN(maxHeight) && s.height() > maxHeight) return false;
            if (s.slope() < minSlope) return false;
            if (!Double.isNaN(maxSlope) && s.slope() > maxSlope) return false;
            if (water == Water.AVOID && s.wet()) return false;
            return true;
        }
    }
}
