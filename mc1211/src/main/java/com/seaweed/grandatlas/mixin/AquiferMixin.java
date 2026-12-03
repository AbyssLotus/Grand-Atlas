package com.seaweed.grandatlas.mixin;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * No aquifer search in the open sky.
 *
 * <p>For every block that isn't rock, 1.21.1's aquifer looks through twelve neighbouring aquifer
 * cells to decide what fills it, even a thousand blocks above the ground where the answer can
 * only be air. In a world that reaches y 1024 that was the largest single cost of chunk
 * generation (12%, profiled 2026-11-11). 26.3 skips it above a level worked out from the highest
 * ground under the chunk ({@code skipSamplingAboveY}); this is that rule, with the same numbers,
 * for Grand Atlas worlds, where the ground level is known exactly.
 */
@Mixin(Aquifer.NoiseBasedAquifer.class)
public abstract class AquiferMixin {
    @Shadow @Final private NoiseChunk noiseChunk;
    @Shadow @Final private Aquifer.FluidPicker globalFluidPicker;
    @Shadow @Final private int minGridX;
    @Shadow @Final private int minGridZ;
    @Shadow @Final private int gridSizeX;
    @Shadow @Final private int gridSizeZ;
    @Shadow private boolean shouldScheduleFluidUpdate;

    @Unique private boolean grandatlas$known;
    @Unique private int grandatlas$skipAbove = Integer.MAX_VALUE;
    /** The height band of the mega-caverns within reach of this chunk, where aquifers place no fluid (empty: lo > hi). */
    @Unique private int grandatlas$dryLo = 1, grandatlas$dryHi = 0;
    /** The height band of the karst systems within reach (core/Karst), where aquifers place no fluid under the ground. */
    @Unique private int grandatlas$karstLo = 1, grandatlas$karstHi = 0;

    /** A bounded floor's shape (core/Floor), or null in an ordinary world. */
    @Unique private com.seaweed.grandatlas.core.Floor grandatlas$floor;
    /** The underside of the last few columns asked (the generator walks a 4x4 cell column by column). */
    @Unique private int[] grandatlas$underKeyX, grandatlas$underKeyZ;
    @Unique private double[] grandatlas$under;
    @Unique private boolean[] grandatlas$underSet;

    @Unique
    private double grandatlas$underside(int x, int z) {
        int i = (x & 3) << 2 | (z & 3);
        if (!grandatlas$underSet[i] || grandatlas$underKeyX[i] != x || grandatlas$underKeyZ[i] != z) {
            // Within the rim's lip and falloff there's no sea either: all open below sea level there is air.
            grandatlas$under[i] = grandatlas$floor.edge(x, z) < grandatlas$floor.reach() ? Double.POSITIVE_INFINITY : grandatlas$floor.underside(x, z);
            grandatlas$underKeyX[i] = x;
            grandatlas$underKeyZ[i] = z;
            grandatlas$underSet[i] = true;
        }
        return grandatlas$under[i];
    }

    @Inject(method = "computeSubstance", at = @At("HEAD"), cancellable = true)
    private void grandatlas$openSky(DensityFunction.FunctionContext context, double density, CallbackInfoReturnable<BlockState> cir) {
        if (density > 0.0) return;
        if (!grandatlas$known) {
            grandatlas$known = true;
            if (((com.seaweed.grandatlas.world.AtlasNoiseChunk) noiseChunk).grandatlas$core() != null) {
                // the highest ground under the aquifer cells this chunk can read (cells are 16 wide, their points up to 9 in)
                int highest = Integer.MIN_VALUE;
                int x1 = (minGridX + gridSizeX - 1) * 16 + 9, z1 = (minGridZ + gridSizeZ - 1) * 16 + 9;
                for (int z = minGridZ * 16; z <= z1; z += 4) {
                    for (int x = minGridX * 16; x <= x1; x += 4) {
                        highest = Math.max(highest, noiseChunk.preliminarySurfaceLevel(x, z));
                    }
                }
                // 26.3: adjusted level (+8), 12 more, up to the top of the next 12-block cell
                grandatlas$skipAbove = (Math.floorDiv(highest + 8 + 12, 12) + 1) * 12 + 10;
                // Mega-caverns: no aquifer water or lava anywhere in their height band near them. The
                // dressing pass (world/SetPieceDressing) clears the cavern's own open space, but the
                // vanilla caves round it kept their aquifer fluid, which poured into the cavern as
                // falls and floods (the user, 2026-11-12: "multiple lava and water leakages").
                // Caverns hold only the lakes DeepWater gives them.
                com.seaweed.grandatlas.core.AtlasCore core = ((com.seaweed.grandatlas.world.AtlasNoiseChunk) noiseChunk).grandatlas$core();
                if (core.floor().bounded()) {
                    grandatlas$floor = core.floor();
                    grandatlas$underKeyX = new int[16];
                    grandatlas$underKeyZ = new int[16];
                    grandatlas$under = new double[16];
                    grandatlas$underSet = new boolean[16];
                }
                double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
                for (int z = minGridZ * 16 - 32; z <= z1 + 32; z += 8) {
                    for (int x = minGridX * 16 - 32; x <= x1 + 32; x += 8) {
                        double[] span = core.megaCaverns().span(x, z);
                        if (span == null) continue;
                        lo = Math.min(lo, span[0]);
                        hi = Math.max(hi, span[1]);
                    }
                }
                if (lo <= hi) {
                    grandatlas$dryLo = (int) Math.floor(lo) - 24;
                    grandatlas$dryHi = (int) Math.ceil(hi) + 24;
                }
                // Karst systems: their passages are part of the density, so the aquifer chose what
                // filled them, and left pockets of water at its own levels hanging in the chambers
                // (the karst check, 2026-11-17). Their water is the core's (world/DeepWater).
                double klo = Double.MAX_VALUE, khi = -Double.MAX_VALUE;
                for (int z = minGridZ * 16 - 16; z <= z1 + 16; z += 16) {
                    for (int x = minGridX * 16 - 16; x <= x1 + 16; x += 16) {
                        com.seaweed.grandatlas.core.Karst.KarstSystem ks = core.karst().near(x, z);
                        if (ks == null || Double.isNaN(ks.base)) continue;
                        klo = Math.min(klo, ks.base - 44); // the flooded level and its shafts
                        khi = Math.max(khi, ks.base + 24 * Math.max(1, ks.levels) + 16);
                    }
                }
                if (klo <= khi) {
                    grandatlas$karstLo = (int) Math.floor(klo);
                    grandatlas$karstHi = (int) Math.ceil(khi);
                }
            }
        }
        int y = context.blockY();
        if (grandatlas$floor != null && y < com.seaweed.grandatlas.core.AtlasCore.SEA_LEVEL
                && y < grandatlas$underside(context.blockX(), context.blockZ())) {
            // Under a bounded floor (core/Floor) and past its rim: open sky, with no sea or lava filling it.
            shouldScheduleFluidUpdate = false;
            cir.setReturnValue(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            return;
        }
        if (y >= grandatlas$dryLo && y <= grandatlas$dryHi) {
            shouldScheduleFluidUpdate = false;
            cir.setReturnValue(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            return;
        }
        if (((com.seaweed.grandatlas.world.AtlasNoiseChunk) noiseChunk).grandatlas$core() != null
                && y >= com.seaweed.grandatlas.core.AtlasCore.MIN_Y + 10
                && y < noiseChunk.preliminarySurfaceLevel(context.blockX(), context.blockZ()) - 4) {
            // No aquifer fluid anywhere under the ground (cave rework, 2026-11-17): the aquifer chose
            // water or lava at its own levels inside Grand Atlas's passages, and it hung in the halls
            // and poured down the galleries (the user's screenshots at y -290 to -455). Underground
            // water is the core's alone (world/DeepWater: cavern lakes and seas, karst rivers, the
            // drowned caves under the sea). The sea and rivers over the ground keep theirs; the lava
            // under y -502 stays.
            shouldScheduleFluidUpdate = false;
            cir.setReturnValue(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            return;
        }
        if (y > grandatlas$skipAbove) {
            shouldScheduleFluidUpdate = false;
            cir.setReturnValue(globalFluidPicker.computeFluid(context.blockX(), y, context.blockZ()).at(y));
        }
    }
}
