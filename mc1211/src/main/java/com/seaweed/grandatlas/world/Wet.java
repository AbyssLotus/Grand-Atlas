package com.seaweed.grandatlas.world;

import com.mojang.serialization.MapCodec;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.ColumnSample;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.SurfaceRules;

/**
 * {@code grandatlas:wet}: true where the terrain core puts river or lake water over the column's
 * ground (by more than a skim). The surface runs before the water is poured, so vanilla's own water
 * condition can't see it. River beds use this: biomes are kept in 4-block cells, so a creek's river
 * biome spilled onto its banks, which got the bed's gravel and showed as grey walls along every creek
 * (the river tour, 2026-11-30). Outside a Grand Atlas world it is always true (nothing changes).
 */
public record Wet() implements SurfaceRules.ConditionSource {
    public static final MapCodec<Wet> MAP_CODEC = MapCodec.unit(Wet::new);
    public static final KeyDispatchDataCodec<Wet> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

    /** Water this far over the ground counts: shallower than that is a skim over a bank. */
    private static final double DEPTH = 0.3;

    @Override
    public KeyDispatchDataCodec<? extends SurfaceRules.ConditionSource> codec() {
        return CODEC;
    }

    @Override
    public SurfaceRules.Condition apply(SurfaceRules.Context context) {
        AtlasCore core = CoreHandle.coreFrom(context.randomState);
        if (core == null) return () -> true;
        return () -> {
            ColumnSample c = core.column(context.blockX, context.blockZ);
            return !Double.isNaN(c.water()) && c.water() > c.height() + DEPTH;
        };
    }
}
