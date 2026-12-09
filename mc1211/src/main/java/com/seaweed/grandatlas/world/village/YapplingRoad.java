package com.seaweed.grandatlas.world.village;

import com.seaweed.grandatlas.core.village.YapplingPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.neoforged.neoforge.common.world.PieceBeardifierModifier;

/**
 * A strip of a Yappling village's road, laid on the ground as it lies: path over grass and dirt,
 * smooth sandstone over sand. Plants on it go. It doesn't shape the ground.
 */
public final class YapplingRoad extends StructurePiece implements PieceBeardifierModifier {
    public YapplingRoad(YapplingPlan.Road r, int y) {
        super(YapplingVillages.ROAD.get(), 0, new BoundingBox(r.x0(), y - 24, r.z0(), r.x1() - 1, y + 24, r.z1() - 1));
    }

    public YapplingRoad(StructurePieceSerializationContext context, CompoundTag tag) {
        super(YapplingVillages.ROAD.get(), tag);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                            BoundingBox chunkBox, ChunkPos chunk, BlockPos pivot) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int x0 = Math.max(boundingBox.minX(), chunkBox.minX()), x1 = Math.min(boundingBox.maxX(), chunkBox.maxX());
        int z0 = Math.max(boundingBox.minZ(), chunkBox.minZ()), z1 = Math.min(boundingBox.maxZ(), chunkBox.maxZ());
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
                BlockState top = level.getBlockState(pos.set(x, y, z));
                // a plant on the ground: the ground is under it
                while (y > level.getMinBuildHeight() && !top.isSolid() && top.getFluidState().isEmpty() && !top.isAir()) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                    top = level.getBlockState(pos.set(x, --y, z));
                }
                BlockState road;
                if (top.is(BlockTags.DIRT)) road = Blocks.DIRT_PATH.defaultBlockState();
                else if (top.is(BlockTags.SAND)) road = Blocks.SMOOTH_SANDSTONE.defaultBlockState();
                else continue;
                level.setBlock(pos, road, 2);
                if (top.is(BlockTags.SAND) && level.getBlockState(pos.set(x, y - 1, z)).isAir()) level.setBlock(pos, Blocks.SANDSTONE.defaultBlockState(), 2);
            }
        }
    }

    @Override
    public BoundingBox getBeardifierBox() {
        return boundingBox;
    }

    @Override
    public TerrainAdjustment getTerrainAdjustment() {
        return TerrainAdjustment.NONE;
    }

    @Override
    public int getGroundLevelDelta() {
        return 0;
    }
}
