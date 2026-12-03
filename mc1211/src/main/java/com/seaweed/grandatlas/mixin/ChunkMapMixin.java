package com.seaweed.grandatlas.mixin;

import com.mojang.datafixers.DataFixer;
import com.seaweed.grandatlas.world.CoreHandle;
import com.seaweed.grandatlas.world.Floors;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.util.thread.BlockableEventLoop;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.entity.ChunkStatusUpdateListener;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells the terrain core which floor a dimension is (docs/FLOOR_API.md).
 *
 * <p>A dimension's random state, which wires its noise router and so binds Grand Atlas's density
 * functions to a core ({@link CoreHandle}), is built here, and here the dimension is known: its key
 * (for floors registered in code) and its generator (for a {@code floor} in its biome source). The
 * floor spec is handed over for the length of that one call. A dimension with no floor gets the
 * ordinary core.
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    private static final String CREATE = "Lnet/minecraft/world/level/levelgen/RandomState;create(Lnet/minecraft/world/level/levelgen/NoiseGeneratorSettings;Lnet/minecraft/core/HolderGetter;J)Lnet/minecraft/world/level/levelgen/RandomState;";

    @Inject(method = "<init>", at = @At(value = "INVOKE", target = CREATE))
    private void grandatlas$floorBefore(ServerLevel level, LevelStorageSource.LevelStorageAccess storage, DataFixer fixer,
                                        StructureTemplateManager templates, Executor dispatcher, BlockableEventLoop<Runnable> mainThread,
                                        LightChunkGetter light, ChunkGenerator generator, ChunkProgressListener progress,
                                        ChunkStatusUpdateListener status, Supplier<DimensionDataStorage> storageSupplier,
                                        int viewDistance, boolean sync, CallbackInfo ci) {
        CoreHandle.pending(Floors.prepare(level, generator));
    }

    @Inject(method = "<init>", at = @At(value = "INVOKE", target = CREATE, shift = At.Shift.AFTER))
    private void grandatlas$floorAfter(ServerLevel level, LevelStorageSource.LevelStorageAccess storage, DataFixer fixer,
                                       StructureTemplateManager templates, Executor dispatcher, BlockableEventLoop<Runnable> mainThread,
                                       LightChunkGetter light, ChunkGenerator generator, ChunkProgressListener progress,
                                       ChunkStatusUpdateListener status, Supplier<DimensionDataStorage> storageSupplier,
                                       int viewDistance, boolean sync, CallbackInfo ci) {
        CoreHandle.pending(null);
    }
}
