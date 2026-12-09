package com.seaweed.grandatlas.core;

/**
 * A 3D carve over one column: what a heightmap can't make (overhangs, undercuts, a cleft that narrows
 * toward its top, a notch under a ledge). The column's height stands at the top of the rock, and the
 * sculpt only takes rock away under it, block by block (outside the world's 4x8x4 interpolation, as
 * the river cut is), so its edges stay sharp and nothing it leaves can float: the rock was already
 * there and joined.
 *
 * <p>A shape that wants one hands it to the core with the column ({@link ColumnSample#sculpt()}); the
 * density takes the minimum of the ground's and {@link #carve}.
 */
public interface Sculpt {
    /** Density cap at a block: negative carves it to air, {@link Double#POSITIVE_INFINITY} leaves it alone. */
    double carve(int x, int y, int z);
}
