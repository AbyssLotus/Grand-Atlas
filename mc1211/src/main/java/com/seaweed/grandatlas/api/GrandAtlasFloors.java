package com.seaweed.grandatlas.api;

import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.ColumnSample;
import com.seaweed.grandatlas.core.Floor;
import com.seaweed.grandatlas.world.CoreHandle;
import com.seaweed.grandatlas.world.Floors;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Grand Atlas's public floor API (docs/FLOOR_API.md): for mods that build worlds out of Grand Atlas
 * dimensions, such as Floorbound's stack of floors.
 *
 * <p>A <b>floor</b> is a dimension whose generator uses Grand Atlas (the {@code grandatlas:atlas} biome
 * source with Grand Atlas's noise settings) and that carries a {@link FloorConfig}: a seed salt, a
 * bounded disc, a theme and landmark pads. The config comes from the {@code floor} field of the
 * dimension's biome source in JSON, or from {@link #register} in code (code wins).
 *
 * <p>Everything here is safe to call from the server thread once the server has started; the
 * lookups that read terrain work out a column of the terrain core (about as costly as a block of
 * world generation, then cached per thread). This package is the stable surface: everything else
 * in Grand Atlas may change between versions.
 */
public final class GrandAtlasFloors {
    private GrandAtlasFloors() {}

    /**
     * Makes a dimension a floor from code, as an alternative to the {@code floor} field in its JSON
     * (this wins when both are given). Call it before the server builds its levels: from your mod's
     * constructor or common setup. The dimension must still use Grand Atlas's generator in its JSON.
     * Registering {@code minecraft:overworld} turns Grand Atlas's own overworld into the floor.
     */
    public static void register(ResourceKey<Level> dimension, FloorConfig config) {
        Floors.register(dimension, config);
    }

    /** True if the level's terrain is Grand Atlas's (a floor or an ordinary Grand Atlas world). */
    public static boolean isGrandAtlas(ServerLevel level) {
        return CoreHandle.coreOf(level) != null;
    }

    /** The floor config in effect for a level, or empty if it isn't a floor. */
    public static Optional<FloorConfig> config(ServerLevel level) {
        return Optional.ofNullable(Floors.of(level));
    }

    /** The floor's shape, or empty if it is endless or not a floor. */
    public static Optional<FloorShape> shape(ServerLevel level) {
        return config(level).flatMap(FloorConfig::shape);
    }

    /** The floor's theme ({@link FloorTheme#ANY} for a level that isn't a floor). */
    public static FloorTheme theme(ServerLevel level) {
        return config(level).map(FloorConfig::theme).orElse(FloorTheme.ANY);
    }

    /**
     * The floor's landmark pads, each with its level filled in (for pads given without one, the
     * natural ground height Grand Atlas chose). Empty for a level that isn't a floor.
     */
    public static List<FloorPad> pads(ServerLevel level) {
        FloorConfig config = Floors.of(level);
        AtlasCore core = CoreHandle.coreOf(level);
        if (config == null || core == null) return List.of();
        Floor floor = core.floor();
        List<FloorPad> out = new ArrayList<>();
        for (int i = 0; i < config.pads().size(); i++) {
            FloorPad p = config.pads().get(i);
            double y = i < floor.pads().size() ? floor.padLevel(i) : Double.NaN;
            out.add(Double.isNaN(y) ? p : new FloorPad(p.x(), p.z(), p.radius(), Optional.of((int) Math.floor(y)), p.blend()));
        }
        return List.copyOf(out);
    }

    /**
     * True if (x, z) is on the floor: inside its rim (the rim's real, slightly wobbling outline).
     * Always true on an endless Grand Atlas level; false on a level that isn't Grand Atlas's.
     */
    public static boolean isOnFloor(ServerLevel level, int x, int z) {
        AtlasCore core = CoreHandle.coreOf(level);
        return core != null && !core.floor().outside(x + 0.5, z + 0.5);
    }

    /**
     * Blocks from (x, z) in to the rim (negative outside it). Empty for a level that isn't Grand
     * Atlas's or has no shape.
     */
    public static OptionalDouble distanceToRim(ServerLevel level, int x, int z) {
        AtlasCore core = CoreHandle.coreOf(level);
        if (core == null || !core.floor().bounded()) return OptionalDouble.empty();
        return OptionalDouble.of(core.floor().edge(x + 0.5, z + 0.5));
    }

    /**
     * The height of the top solid block of the generated ground at (x, z), as the terrain core plans
     * it (before caves, structures, trees and anything placed later; rivers and lakes are cut, their
     * water is not counted). Empty for a level that isn't Grand Atlas's, or past a floor's rim.
     */
    public static OptionalInt surfaceHeight(ServerLevel level, int x, int z) {
        AtlasCore core = CoreHandle.coreOf(level);
        if (core == null || core.floor().outside(x + 0.5, z + 0.5)) return OptionalInt.empty();
        return OptionalInt.of(core.column(x, z).surfaceY());
    }

    /**
     * The surface of the river, lake or sea over (x, z) (the top water block's height), or empty if the
     * ground there is dry or the level isn't Grand Atlas's.
     */
    public static OptionalInt waterHeight(ServerLevel level, int x, int z) {
        AtlasCore core = CoreHandle.coreOf(level);
        if (core == null || core.floor().outside(x + 0.5, z + 0.5)) return OptionalInt.empty();
        ColumnSample c = core.column(x, z);
        if (!Double.isNaN(c.water()) && c.water() > c.height()) return OptionalInt.of((int) Math.floor(c.water()));
        if (c.height() < AtlasCore.SEA_LEVEL - 1) return OptionalInt.of(AtlasCore.SEA_LEVEL - 1);
        return OptionalInt.empty();
    }
}
