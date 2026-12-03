package com.seaweed.grandatlas.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;

/**
 * A landmark pad: level, buildable ground for a hub town, a tower or a gate. Within {@code radius}
 * of (x, z) the ground is flat at {@code y}; over the next {@code blend} blocks it eases back into
 * the land round it. Rivers are routed round it, and set pieces, caverns, sky isles and structures
 * keep off it. Caves don't open in it.
 *
 * <p>JSON: {@code {"x": 0, "z": 0, "radius": 48, "y": 80, "blend": 32}}; {@code y} and {@code blend}
 * are optional.
 *
 * @param x      the pad's centre
 * @param z      the pad's centre
 * @param radius the flat part's radius in blocks
 * @param y      the top block's height; empty for the natural ground there (the land before rivers,
 *               averaged over the pad, never under sea level + 2)
 * @param blend  blocks over which the pad eases into the land; given as -1 (or left out) it is half the
 *               radius, at least 16
 */
public record FloorPad(int x, int z, int radius, Optional<Integer> y, int blend) {
    public FloorPad {
        if (radius < 1) throw new IllegalArgumentException("A floor pad's radius must be at least 1");
        if (blend < 0) blend = Math.max(16, radius / 2);
    }

    public static final Codec<FloorPad> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("x").forGetter(FloorPad::x),
            Codec.INT.fieldOf("z").forGetter(FloorPad::z),
            Codec.intRange(1, 4096).fieldOf("radius").forGetter(FloorPad::radius),
            Codec.INT.optionalFieldOf("y").forGetter(FloorPad::y),
            Codec.intRange(-1, 4096).optionalFieldOf("blend", -1).forGetter(FloorPad::blend)
    ).apply(i, FloorPad::new));

    /** A pad at the natural ground height with the default blend. */
    public static FloorPad at(int x, int z, int radius) {
        return new FloorPad(x, z, radius, Optional.empty(), -1);
    }

    /** A pad at a fixed height with the default blend. */
    public static FloorPad at(int x, int z, int radius, int y) {
        return new FloorPad(x, z, radius, Optional.of(y), -1);
    }
}
