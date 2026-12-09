package com.seaweed.grandatlas.world.village;

import com.mojang.serialization.MapCodec;
import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.core.village.YapplingPlan;
import com.seaweed.grandatlas.world.CoreHandle;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * {@code grandatlas:yappling_village}: a Yappling village where {@link YapplingPlan} finds one. The
 * structure set (data/grandatlas/worldgen/structure_set/yappling_village.json) must use the plan's
 * grid, so the village the game builds is the one the trees keep out of. Its biomes are the whole
 * overworld: the plan picks jungles, savannas and deserts from the terrain core itself.
 */
public final class YapplingVillage extends Structure {
    public static final MapCodec<YapplingVillage> CODEC = simpleCodec(YapplingVillage::new);

    public YapplingVillage(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        AtlasCore core = CoreHandle.coreFrom(context.randomState());
        if (core == null) return Optional.empty();
        ChunkPos chunk = context.chunkPos();
        YapplingPlan.Plan plan = YapplingPlan.at(core, context.seed(), chunk.x, chunk.z);
        if (plan == null) return Optional.empty();
        BlockPos at = new BlockPos(plan.cx(), plan.pieces().get(0).groundY(), plan.cz());
        StructureTemplateManager templates = context.structureTemplateManager();
        return Optional.of(new GenerationStub(at, builder -> addPieces(builder, plan, templates)));
    }

    private static void addPieces(StructurePiecesBuilder builder, YapplingPlan.Plan plan, StructureTemplateManager templates) {
        int roadY = plan.pieces().get(0).groundY();
        for (YapplingPlan.Road r : plan.roads()) builder.addPiece(new YapplingRoad(r, roadY)); // first: they read the ground before the houses stand on it
        for (YapplingPlan.Placement p : plan.pieces()) builder.addPiece(new YapplingPiece(templates, p));
    }

    @Override
    public StructureType<?> type() {
        return YapplingVillages.VILLAGE.get();
    }
}
