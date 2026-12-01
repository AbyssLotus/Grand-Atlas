package com.seaweed.grandatlas.world;

import com.mojang.serialization.MapCodec;
import com.seaweed.grandatlas.core.AtlasCore;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Structures' terrain adaptation (the "beardifier": ground built up under a structure, slopes cut
 * away above it), scaled to Grand Atlas's ground. The beardifier adds a set amount of density, and how
 * many blocks of ground that is depends on how fast the terrain's density changes per block. Grand
 * Atlas's changes {@link AtlasCore#GRADIENT} (0.1) a block everywhere; vanilla's about 0.01 a block over
 * its surface and 0.04 under it. So a structure on a slope got a quarter of the fill and carving it
 * was made for, and stood on bare foundations over the drop (IDAS's Haunted Manor in the Shark pack,
 * 2026-11-30; villages the same, less visibly).
 *
 * <p>Fill (positive) is scaled by {@link #FILL} so the beard's own falloff decides how deep it reaches,
 * as in vanilla; carving (negative) by {@link #CARVE}, the ratio of the two gradients under the surface.
 * Wraps the marker {@code NoiseChunk} adds to the final density, so the game swaps in its beardifier
 * inside here as usual. Never serialized.
 */
public record BeardScale(DensityFunction child) implements DensityFunction {
    /** Ground built up under a structure: vanilla's ~0.01 density a block over its surface against 0.1. */
    public static final double FILL = 8;
    /** Ground cut away above a structure: vanilla's ~0.04 a block under its surface against 0.1. */
    public static final double CARVE = 2.5;

    private static final MapCodec<BeardScale> MAP_CODEC = MapCodec.unit(() -> {
        throw new UnsupportedOperationException("grandatlas BeardScale is built in code, never read from data");
    });
    private static final KeyDispatchDataCodec<BeardScale> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

    private static double scale(double v) {
        return v > 0 ? v * FILL : v * CARVE;
    }

    @Override
    public double compute(FunctionContext context) {
        return scale(child.compute(context));
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        child.fillArray(array, provider);
        for (int i = 0; i < array.length; i++) array[i] = scale(array[i]);
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return visitor.apply(new BeardScale(child.mapAll(visitor)));
    }

    @Override
    public double minValue() {
        return scale(child.minValue());
    }

    @Override
    public double maxValue() {
        return scale(child.maxValue());
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}
