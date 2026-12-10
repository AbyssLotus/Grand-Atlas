package com.seaweed.grandatlas.mixin;

import com.seaweed.grandatlas.core.AtlasCore;
import com.seaweed.grandatlas.world.CoreHandle;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Structures (vanilla's and other mods') may run into Grand Atlas's set pieces: a mineshaft
 * opening into an Aurora Vault or a city arm reaching the Hollow is part of the fun (the user,
 * 2026-11-10). Only the parts nothing may be built through are kept clear: the vault's hanging
 * lake, well and rising fall, the Worldroot's trunk and taproot, Titan's skull
 * ({@link com.seaweed.grandatlas.core.SetPieces#guarded}). A structure keeps every piece that
 * stays out of those; the pieces that would cross them are left out, so a mineshaft simply ends
 * at the rock short of the lake. Worlds that aren't Grand Atlas's are untouched.
 */
@Mixin(Structure.class)
public abstract class StructureMixin {
    /** Our biomes standing in for vanilla ones, for other mods' structures ({@link com.seaweed.grandatlas.world.StructureHosts}). */
    @com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "biomes", at = @At("RETURN"))
    private net.minecraft.core.HolderSet<Biome> grandatlas$ourBiomesToo(net.minecraft.core.HolderSet<Biome> own) {
        net.minecraft.core.HolderSet<Biome> w = com.seaweed.grandatlas.world.StructureHosts.widened((Structure) (Object) this);
        return w != null ? w : own;
    }

    /**
     * Villages stand on rivers and lakes (the user, 2026-11-10: "make villages generate along
     * rivers"): one whose chunk has no river or lake within about 56 blocks of its middle, or sits in
     * the water itself, is not built. The village grid is made denser to make up for it
     * (tools/gen_data.py, structure_set/villages).
     *
     * <p>Decided here, before the village is assembled. The first version decided afterwards, so every
     * candidate far from water was built in full and thrown away: {@code /locate structure
     * #minecraft:village} from dry country ran for over a minute and the server's watchdog killed it
     * (2026-11-10), and a cartographer's map search would have done the same.
     */
    @Inject(method = "generate", at = @At("HEAD"), cancellable = true, require = 0)
    private void grandatlas$villagesByWater(RegistryAccess registries, ChunkGenerator generator, BiomeSource biomes, RandomState randomState,
                                            StructureTemplateManager templates, long seed, ChunkPos chunk, int references,
                                            LevelHeightAccessor heights, Predicate<Holder<Biome>> validBiome,
                                            CallbackInfoReturnable<StructureStart> cir) {
        // 1.21.1 doesn't pass the structure's registry entry (26.3 does), so it is looked up for its tags.
        Structure self = (Structure) (Object) this;
        net.minecraft.core.Holder<Structure> holder = registries.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).wrapAsHolder(self);
        if (!holder.is(net.minecraft.tags.StructureTags.VILLAGE)) return;
        // Only the game's own villages. Other mods put theirs in the same tag (Integrated Villages'
        // airship, pirate and sunken villages), and those are sited by their own rules: a sunken
        // village is meant to be in the sea, which this rule would never allow.
        if (!holder.unwrapKey().map(k -> k.location().getNamespace().equals("minecraft")).orElse(false)) return;
        AtlasCore core = CoreHandle.coreFrom(randomState);
        if (core == null) return;
        if (!grandatlas$byWater(core, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ())) cir.setReturnValue(StructureStart.INVALID_START);
    }

    @Inject(method = "generate", at = @At("RETURN"), cancellable = true, require = 0)
    private void grandatlas$clearOfSetPieces(RegistryAccess registries, ChunkGenerator generator, BiomeSource biomes, RandomState randomState,
                                             StructureTemplateManager templates, long seed, ChunkPos chunk, int references,
                                             LevelHeightAccessor heights, Predicate<Holder<Biome>> validBiome,
                                             CallbackInfoReturnable<StructureStart> cir) {
        StructureStart start = cir.getReturnValue();
        if (start == null || !start.isValid()) return;
        AtlasCore core = CoreHandle.coreFrom(randomState);
        if (core == null) return;
        BoundingBox b = start.getBoundingBox();
        // A Floorbound floor (core/Floor, docs/FLOOR_API.md): pieces past its rim, through its underside or
        // on a landmark pad are left out too, the same way.
        com.seaweed.grandatlas.core.Floor floor = core.floor();
        boolean onFloor = !floor.active() || floor.holdsBox(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxZ());
        if (onFloor && !core.setPieces().guarded(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ())) return;
        if (!onFloor && start.getStructure().step() == net.minecraft.world.level.levelgen.GenerationStep.Decoration.SURFACE_STRUCTURES) {
            cir.setReturnValue(StructureStart.INVALID_START); // half a village is worse than none: the whole of it goes
            return;
        }
        java.util.List<net.minecraft.world.level.levelgen.structure.StructurePiece> kept = new java.util.ArrayList<>();
        for (net.minecraft.world.level.levelgen.structure.StructurePiece piece : start.getPieces()) {
            BoundingBox pb = piece.getBoundingBox();
            if (!core.setPieces().guarded(pb.minX(), pb.minY(), pb.minZ(), pb.maxX(), pb.maxY(), pb.maxZ())
                    && (onFloor || floor.holdsBox(pb.minX(), pb.minY(), pb.minZ(), pb.maxX(), pb.maxZ()))) kept.add(piece);
        }
        if (kept.size() == start.getPieces().size()) return;
        cir.setReturnValue(kept.isEmpty() ? StructureStart.INVALID_START
                : new StructureStart(start.getStructure(), start.getChunkPos(), start.getReferences(),
                        new net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer(kept)));
    }

    /**
     * Surface structures only on ground that suits them (M8, {@link com.seaweed.grandatlas.world.StructureGround}):
     * not on a steep slope, in a river or lake, or against a cliff. Here, where both building a
     * structure and checking for one (locate, maps) find its start, so they agree.
     */
    @Inject(method = "findValidGenerationPoint", at = @At("RETURN"), cancellable = true, require = 1)
    private void grandatlas$onGoodGround(Structure.GenerationContext context,
                                         CallbackInfoReturnable<java.util.Optional<Structure.GenerationStub>> cir) {
        java.util.Optional<Structure.GenerationStub> stub = cir.getReturnValue();
        if (stub == null || stub.isEmpty()) return;
        Structure self = (Structure) (Object) this;
        // Other surface structures (vanilla villages, outposts, camps) keep clear of a Yappling village's walls.
        if (!(self instanceof com.seaweed.grandatlas.world.village.YapplingVillage)
                && self.step() == net.minecraft.world.level.levelgen.GenerationStep.Decoration.SURFACE_STRUCTURES) {
            AtlasCore vc = CoreHandle.coreFrom(context.randomState());
            if (vc != null && vc.villagesOn()) {
                net.minecraft.core.BlockPos q = stub.get().position();
                com.seaweed.grandatlas.core.village.YapplingPlan.Plan v = com.seaweed.grandatlas.core.village.YapplingPlan.near(vc, vc.villageSeed(), q.getX(), q.getZ(), 64);
                if (v != null && v.inside(q.getX(), q.getZ(), 64)) {
                    cir.setReturnValue(java.util.Optional.empty());
                    return;
                }
            }
        }
        if (!com.seaweed.grandatlas.world.StructureGround.judged(self, context.registryAccess())) return;
        AtlasCore core = CoreHandle.coreFrom(context.randomState());
        if (core == null) return;
        net.minecraft.core.BlockPos p = stub.get().position();
        if (com.seaweed.grandatlas.world.StructureGround.fault(core, self, p.getX(), p.getZ()) != null) cir.setReturnValue(java.util.Optional.empty());
    }

    private static boolean grandatlas$byWater(AtlasCore core, int x, int z) {
        if (grandatlas$water(core.column(x, z))) return false; // not in it
        for (int r = 14; r <= 84; r += 14) {
            for (int k = 0; k < 12; k++) {
                double a = k * Math.PI / 6;
                if (grandatlas$water(core.column(x + (int) (Math.cos(a) * r), z + (int) (Math.sin(a) * r)))) return true;
            }
        }
        return false;
    }

    /** A river or lake (not the sea). */
    private static boolean grandatlas$water(com.seaweed.grandatlas.core.ColumnSample c) {
        return !Double.isNaN(c.water()) && !c.biome().name().endsWith("OCEAN") || c.biome() == com.seaweed.grandatlas.core.BiomeKind.RIVER;
    }
}
