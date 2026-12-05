package com.seaweed.grandatlas.core.region;

import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.BiomeKind;
import com.seaweed.grandatlas.core.ColumnSample;
import com.seaweed.grandatlas.core.FloorSpec;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A fixed region setup for the self-check and the probes, after the user's example tree (Floorbound's
 * docs/GA_REGIONS_SPEC.md): a canyon with ravines, a cave holding a socket-only dungeon and maybe an
 * inlet; mines; groves and ruin fields to fill; a town on the floor's pad.
 */
public final class TestRegions {
    private TestRegions() {}

    /** A 2 km disc with a pad at its centre, no sea: like a Floorbound floor. */
    public static FloorSpec floor(long salt) {
        return new FloorSpec(true, salt, true, 0, 0, 2000, FloorSpec.DEFAULT_FALLOFF, FloorSpec.DEFAULT_RIM_Y,
                FloorSpec.DEFAULT_UNDERSIDE_DEPTH, Double.NaN, List.of(new FloorSpec.Pad(0.5, 0.5, 48, Double.NaN, 24)),
                Set.of("volcanic_wastes", "volcanic_chain"), false);
    }

    public static RegionsSpec spec() {
        Set<Integer> dry = Set.of(BiomeKind.DESERT.ordinal(), BiomeKind.BADLANDS.ordinal(), BiomeKind.SAVANNA.ordinal(),
                BiomeKind.PLAINS.ordinal(), BiomeKind.MEADOW.ordinal());
        RegionDef.Land canyonLand = new RegionDef.Land(dry::contains, 70, Double.NaN, RegionDef.Land.Water.AVOID, 0, Double.NaN);
        RegionDef canyon = new RegionDef("test:canyon", 120, 240, 0.35, 0.6, canyonLand, RegionDef.Overlap.NONE,
                List.of(new RegionDef.Child("test:ravine", 0, 2, 1), new RegionDef.Child("test:cave", 1, 1, 1),
                        new RegionDef.Child("test:small_inlet", 1, 1, 0.5)),
                List.of(), false, -1);
        RegionDef ravine = new RegionDef("test:ravine", 40, 70, 0.2, 0.35, RegionDef.Land.ANY, RegionDef.Overlap.NONE,
                List.of(), List.of(), false, -1);
        RegionDef cave = new RegionDef("test:cave", 30, 50, 0.6, 1, RegionDef.Land.ANY, RegionDef.Overlap.NONE,
                List.of(new RegionDef.Child("test:dungeon", 1, 1, 1)), List.of(), false, -1);
        RegionDef dungeon = new RegionDef("test:dungeon", 14, 20, 0.8, 1, RegionDef.Land.ANY, RegionDef.Overlap.NONE,
                List.of(), List.of(new RegionDef.SocketDef("dungeon_entrance", "cave_wall", 1)), true, -1);
        RegionDef inlet = new RegionDef("test:small_inlet", 24, 40, 0.5, 0.9, RegionDef.Land.ANY, RegionDef.Overlap.NONE,
                List.of(), List.of(), false, -1);
        RegionDef mine = new RegionDef("test:mine", 50, 90, 0.5, 0.9,
                new RegionDef.Land(b -> true, 80, Double.NaN, RegionDef.Land.Water.AVOID, 0.15, Double.NaN), RegionDef.Overlap.NONE,
                List.of(), List.of(new RegionDef.SocketDef("mine_mouth", "surface", 1)), false, -1);
        RegionDef grove = new RegionDef("test:grove_hollow", 80, 160, 0.5, 0.9,
                new RegionDef.Land(b -> true, Double.NaN, Double.NaN, RegionDef.Land.Water.ANY, 0, 0.6), RegionDef.Overlap.NONE,
                List.of(), List.of(), false, -1);
        RegionDef ruins = new RegionDef("test:ruin_field", 60, 120, 0.5, 1,
                new RegionDef.Land(b -> true, Double.NaN, Double.NaN, RegionDef.Land.Water.AVOID, 0, 0.4), RegionDef.Overlap.NONE,
                List.of(), List.of(new RegionDef.SocketDef("ruin", "surface", 3)), false, -1);
        RegionDef town = new RegionDef("test:town", 90, 90, 1, 1, RegionDef.Land.ANY, RegionDef.Overlap.ANY,
                List.of(), List.of(new RegionDef.SocketDef("town_center", "center", 1), new RegionDef.SocketDef("building_lot", "surface", 4)),
                true, 0);
        Map<String, RegionDef> defs = Map.of(canyon.id(), canyon, ravine.id(), ravine, cave.id(), cave, dungeon.id(), dungeon,
                inlet.id(), inlet, mine.id(), mine, grove.id(), grove, ruins.id(), ruins, town.id(), town);
        return new RegionsSpec(
                List.of(new RegionsSpec.Count("test:town", 1), new RegionsSpec.Count("test:canyon", 1), new RegionsSpec.Count("test:mine", 2)),
                List.of(new RegionsSpec.Weighted("test:grove_hollow", 3), new RegionsSpec.Weighted("test:ruin_field", 2)),
                0.35, RegionsSpec.DEFAULT_MAX_DEPTH, RegionsSpec.DEFAULT_SPACING, defs);
    }

    /** The probe the self-check uses: the core's planned ground, wet where river or lake water stands, biome by kind. */
    public static RegionPlacer.Probe probe(AtlasCore core) {
        return (x, z) -> {
            ColumnSample c = core.column(x, z);
            boolean wet = !Double.isNaN(c.water()) && c.water() > c.height() + 0.3 || c.isOcean();
            return new RegionPlacer.Sample(c.height(), wet, c.biome().ordinal(), 0, c.site() != null);
        };
    }

    /** The map for a core built on {@link #floor}: the seed mixes the core's with the spec's. */
    public static RegionMap build(AtlasCore core) {
        return RegionPlacer.build(core.floor(), spec(), core.seed() ^ 0x7E57L, probe(core));
    }
}
