package com.seaweed.grandatlas.world;

import com.seaweed.grandatlas.world.village.YapplingVillages;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;

/** Ground that trees, bamboo and huge mushrooms keep out of: a Yappling village's streets and walls. */
public final class Clearing {
    private Clearing() {}

    /** Inside a Yappling village's walls (and a block past them), or a crown {@code crown} blocks wide reaching over them. */
    public static boolean keepsClear(WorldGenLevel level, BlockPos pos, int crown) {
        if (keepsClear(level, pos)) return true;
        return crown > 0 && YapplingVillages.keepsClear(level, pos.getX(), pos.getZ(), crown);
    }

    /** Inside a Yappling village's walls (and a block past them): its streets stay clear. */
    public static boolean keepsClear(WorldGenLevel level, BlockPos pos) {
        return YapplingVillages.keepsClear(level, pos.getX(), pos.getZ(), 1);
    }
}
