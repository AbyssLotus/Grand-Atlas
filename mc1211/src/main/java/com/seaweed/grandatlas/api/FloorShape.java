package com.seaweed.grandatlas.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;

/**
 * The bounded shape of a floor: a disc of land with a floating island's rim and underside, and air
 * all round it. Only {@code "disc"} exists for now.
 *
 * <p>JSON (every field but {@code radius} optional):
 * <pre>{@code
 * "shape": {"type": "disc", "center_x": 0, "center_z": 0, "radius": 2000,
 *           "falloff": 96, "rim_y": 67, "underside_depth": 600, "underside_width": 1100}
 * }</pre>
 *
 * @param centerX        the disc's centre, in blocks
 * @param centerZ        the disc's centre, in blocks
 * @param radius         blocks from the centre to the rim (the rim wobbles a few percent and frays by a few blocks)
 * @param falloff        how far in from the rim the ground starts to round off down to it (default 96)
 * @param rimY           the height the ground comes down to at the rim, where the underside begins (default 67)
 * @param undersideDepth how far under the rim the underside reaches at its deepest; it stops at the world's floor (default 600)
 * @param undersideWidth how far in from the rim the underside takes to reach that depth (default 55% of the radius)
 */
public record FloorShape(double centerX, double centerZ, double radius, double falloff, double rimY,
                         double undersideDepth, Optional<Double> undersideWidth) {

    public static final double DEFAULT_FALLOFF = 96;
    public static final double DEFAULT_RIM_Y = 67;
    public static final double DEFAULT_UNDERSIDE_DEPTH = 600;

    public static final Codec<FloorShape> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.validate(t -> t.equals("disc") ? DataResult.success(t) : DataResult.error(() -> "Grand Atlas floors are discs for now; unknown shape type '" + t + "'"))
                    .optionalFieldOf("type", "disc").forGetter(s -> "disc"),
            Codec.DOUBLE.optionalFieldOf("center_x", 0.0).forGetter(FloorShape::centerX),
            Codec.DOUBLE.optionalFieldOf("center_z", 0.0).forGetter(FloorShape::centerZ),
            Codec.doubleRange(64, 1_000_000).fieldOf("radius").forGetter(FloorShape::radius),
            Codec.doubleRange(8, 4096).optionalFieldOf("falloff", DEFAULT_FALLOFF).forGetter(FloorShape::falloff),
            Codec.DOUBLE.optionalFieldOf("rim_y", DEFAULT_RIM_Y).forGetter(FloorShape::rimY),
            Codec.doubleRange(0, 4096).optionalFieldOf("underside_depth", DEFAULT_UNDERSIDE_DEPTH).forGetter(FloorShape::undersideDepth),
            Codec.doubleRange(16, 1_000_000).optionalFieldOf("underside_width").forGetter(FloorShape::undersideWidth)
    ).apply(i, (type, cx, cz, r, f, rim, depth, width) -> new FloorShape(cx, cz, r, f, rim, depth, width)));

    /** A disc with the default rim and underside. */
    public static FloorShape disc(double centerX, double centerZ, double radius) {
        return new FloorShape(centerX, centerZ, radius, DEFAULT_FALLOFF, DEFAULT_RIM_Y, DEFAULT_UNDERSIDE_DEPTH, Optional.empty());
    }
}
