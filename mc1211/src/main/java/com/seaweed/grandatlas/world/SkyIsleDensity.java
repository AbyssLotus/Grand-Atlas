package com.seaweed.grandatlas.world;

import com.mojang.serialization.MapCodec;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.Floor;
import com.seaweed.grandatlas.core.SkyIsles;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * {@code grandatlas:sky_isles}: the floating isles' density ({@link SkyIsles}). The generated final
 * density takes the larger of the world's own and this, outside every cut, so a river or cave
 * under an isle never holes it. Per block, not interpolated; columns with no isle over them
 * answer at once from the per-column table.
 *
 * <p>On a bounded floor (core/Floor) it also holds the floor's underside shut: the few blocks over
 * the underside are solid whatever the caves did there, so no cave opens out of the bottom of the
 * island ({@link Floor#SHELL}).
 */
public final class SkyIsleDensity implements DensityFunction, CoreHandle.CoreFunction {
    public static final MapCodec<SkyIsleDensity> MAP_CODEC = MapCodec.unit(SkyIsleDensity::new);
    public static final KeyDispatchDataCodec<SkyIsleDensity> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

    /** A column's isles, and the floor's solid shell over its underside ({@code shellLo > shellHi}: none). */
    private record Col(List<SkyIsles.Isle> isles, int shellLo, int shellHi) {}

    private final @Nullable AtlasCore core;
    private final PerColumn<Col> columns;

    public SkyIsleDensity() {
        this(null);
    }

    private SkyIsleDensity(@Nullable AtlasCore core) {
        this.core = core;
        this.columns = new PerColumn<>((x, z) -> {
            AtlasCore c = CoreHandle.require(this.core);
            List<SkyIsles.Isle> isles = c.skyIsles().near(x, z);
            int lo = 1, hi = 0;
            if (c.floor().bounded()) {
                double u = c.floor().underside(x, z);
                if (u < AtlasCore.MAX_Y && u > AtlasCore.MIN_Y) {
                    lo = (int) Math.ceil(u);
                    hi = Math.min(lo + (int) Floor.SHELL, c.column(x, z).surfaceY() - 3);
                }
            }
            return new Col(isles, lo, hi);
        });
    }

    @Override
    public @Nullable AtlasCore boundCore() {
        return core;
    }

    @Override
    public double compute(FunctionContext context) {
        int x = context.blockX(), y = context.blockY(), z = context.blockZ();
        Col col = columns.get(x, z);
        double shell = y >= col.shellLo && y <= col.shellHi ? 1.0 : SkyIsles.NONE;
        if (col.isles.isEmpty()) return shell;
        return Math.max(shell, CoreHandle.require(core).skyIsles().density(col.isles, x, y, z));
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        provider.fillAllDirectly(array, this);
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        AtlasCore wiring = CoreHandle.wiring();
        return visitor.apply(wiring != null && wiring != core ? new SkyIsleDensity(wiring) : this);
    }

    @Override
    public double minValue() {
        return SkyIsles.NONE;
    }

    @Override
    public double maxValue() {
        return AtlasCore.DENSITY_BOUND;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}
