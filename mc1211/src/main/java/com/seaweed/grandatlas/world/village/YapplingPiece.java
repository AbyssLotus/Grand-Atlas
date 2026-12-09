package com.seaweed.grandatlas.world.village;

import com.seaweed.grandatlas.GrandAtlas;
import com.seaweed.grandatlas.core.village.YapplingPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.neoforged.neoforge.common.world.PieceBeardifierModifier;

/**
 * One of the user's builds in a Yappling village (data/grandatlas/structure/yappling/), turned and set
 * with its ground layer on the ground. The ground is shaped to it as round a vanilla village's houses
 * (beard_thin), from its ground layer, not its bottom: the smith's cellar stays under the ground.
 */
public final class YapplingPiece extends StructurePiece implements PieceBeardifierModifier {
    private final String template;
    private final Rotation rotation;
    private final BlockPos origin;
    private final int ground;
    /** For a wall post: the world directions (bit per direction) no wall joins it from, whose top it trims. */
    private final int open;

    public YapplingPiece(StructureTemplateManager templates, YapplingPlan.Placement p) {
        super(YapplingVillages.PIECE.get(), 0, widen(box(templates, p), p.open()));
        this.template = p.kind().template;
        this.rotation = Rotation.values()[p.rotation()];
        this.origin = origin(templates, p);
        this.ground = p.kind().ground;
        this.open = p.open();
        StructureTemplate t = templates.getOrCreate(id(template));
        int w = footprint().getXSpan(), d = footprint().getZSpan();
        if (w != p.x1() - p.x0() || d != p.z1() - p.z0()) {
            GrandAtlas.LOG.warn("Grand Atlas: yappling/{} is {}x{} turned, the plan expected {}x{} (size {})", template, w, d, p.x1() - p.x0(), p.z1() - p.z0(), t.getSize());
        }
    }

    public YapplingPiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(YapplingVillages.PIECE.get(), tag);
        this.template = tag.getString("Template");
        this.rotation = Rotation.values()[tag.getInt("Rot") & 3];
        this.origin = new BlockPos(tag.getInt("OX"), tag.getInt("OY"), tag.getInt("OZ"));
        this.ground = tag.getInt("Ground");
        this.open = tag.getInt("Open");
    }

    /** A trimmed post reaches a block past its footprint, where the trim's stairs go. */
    private static BoundingBox widen(BoundingBox b, int open) {
        return open == 0 ? b : new BoundingBox(b.minX() - 1, b.minY(), b.minZ() - 1, b.maxX() + 1, b.maxY(), b.maxZ() + 1);
    }

    /** The template's own box. */
    private BoundingBox footprint() {
        BoundingBox b = boundingBox;
        return open == 0 ? b : new BoundingBox(b.minX() + 1, b.minY(), b.minZ() + 1, b.maxX() - 1, b.maxY(), b.maxZ() - 1);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putString("Template", template);
        tag.putInt("Rot", rotation.ordinal());
        tag.putInt("OX", origin.getX());
        tag.putInt("OY", origin.getY());
        tag.putInt("OZ", origin.getZ());
        tag.putInt("Ground", ground);
        tag.putInt("Open", open);
    }

    private static ResourceLocation id(String template) {
        return ResourceLocation.fromNamespaceAndPath(GrandAtlas.MOD_ID, "yappling/" + template);
    }

    private static StructurePlaceSettings settings(Rotation rotation) {
        return new StructurePlaceSettings().setRotation(rotation).setKnownShape(true).addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK).addProcessor(YapplingVillages.AttachEntities.INSTANCE);
    }

    private StructurePlaceSettings placing() {
        return settings(rotation).addProcessor(new YapplingVillages.Loot(template));
    }

    /** Where the template's origin goes so its turned footprint starts at the plan's corner. */
    private static BlockPos origin(StructureTemplateManager templates, YapplingPlan.Placement p) {
        StructureTemplate t = templates.getOrCreate(id(p.kind().template));
        BoundingBox b0 = t.getBoundingBox(settings(Rotation.values()[p.rotation()]), BlockPos.ZERO);
        return new BlockPos(p.x0() - b0.minX(), p.baseY(), p.z0() - b0.minZ());
    }

    private static BoundingBox box(StructureTemplateManager templates, YapplingPlan.Placement p) {
        StructureTemplate t = templates.getOrCreate(id(p.kind().template));
        return t.getBoundingBox(settings(Rotation.values()[p.rotation()]), origin(templates, p));
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                            BoundingBox chunkBox, ChunkPos chunk, BlockPos pivot) {
        StructureTemplate t = level.getLevel().getStructureManager().getOrCreate(id(template));
        StructurePlaceSettings s = placing().setBoundingBox(chunkBox);
        t.placeInWorld(level, origin, origin, s, random, 2);
        if (open != 0) trim(level, chunkBox);
    }

    /**
     * A post's top on the sides no wall joins: the walls' slab in the middle of that side and their row of
     * upturned stairs just outside it, so the stairs lining the walls run on round the post (the user,
     * 2026-12-09). Where two such sides meet the stairs turn the corner.
     */
    private void trim(WorldGenLevel level, BoundingBox chunkBox) {
        BoundingBox b = footprint();
        int x0 = b.minX(), z0 = b.minZ(), y = origin.getY() + 8;
        BlockState slab = Blocks.SMOOTH_SANDSTONE_SLAB.defaultBlockState();
        java.util.List<BlockPos> stairs = new java.util.ArrayList<>();
        for (int d = 0; d < 4; d++) {
            if ((open >> d & 1) == 0) continue;
            Direction out = Direction.from2DDataValue((d + 2) & 3); // 2D values: south 0, west 1, north 2, east 3
            BlockPos mid = new BlockPos(x0 + 1 + out.getStepX(), y, z0 + 1 + out.getStepZ());
            set(level, chunkBox, mid, slab);
            BlockState stair = Blocks.SMOOTH_SANDSTONE_STAIRS.defaultBlockState().setValue(StairBlock.HALF, Half.TOP).setValue(StairBlock.FACING, out.getOpposite());
            for (int k = -1; k <= 1; k++) {
                Direction along = out.getClockWise();
                BlockPos p = mid.relative(out).relative(along, k);
                if (set(level, chunkBox, p, stair)) stairs.add(p);
            }
            // the corner beyond, if the next side round is open too
            int next = (d + 1) & 3;
            if ((open >> next & 1) != 0) {
                Direction out2 = Direction.from2DDataValue((next + 2) & 3);
                BlockPos c = mid.relative(out).relative(out2, 2);
                if (set(level, chunkBox, c, stair)) stairs.add(c);
            }
        }
        for (BlockPos p : stairs) {
            BlockState st = level.getBlockState(p);
            if (st.is(Blocks.SMOOTH_SANDSTONE_STAIRS)) level.setBlock(p, Block.updateFromNeighbourShapes(st, level, p), 2);
        }
    }

    private static boolean set(WorldGenLevel level, BoundingBox chunkBox, BlockPos p, BlockState state) {
        if (!chunkBox.isInside(p)) return false;
        BlockState was = level.getBlockState(p);
        if (!was.isAir() && !was.canBeReplaced()) return false;
        level.setBlock(p, state, 2);
        return true;
    }

    @Override
    public Rotation getRotation() {
        return rotation;
    }

    @Override
    public BoundingBox getBeardifierBox() {
        return footprint();
    }

    @Override
    public TerrainAdjustment getTerrainAdjustment() {
        return TerrainAdjustment.BEARD_THIN;
    }

    @Override
    public int getGroundLevelDelta() {
        return ground + 1; // the land is kept up to the ground layer, which takes its top block, and cleared above
    }
}
