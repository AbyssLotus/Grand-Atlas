package com.seaweed.grandatlas.mixin;

import com.seaweed.grandatlas.world.region.dress.Dressing;
import net.minecraft.world.level.levelgen.feature.AbstractHugeMushroomFeature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.HugeMushroomFeatureConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Huge mushrooms keep out of a region's clearing too (docs/REGIONS.md). */
@Mixin(AbstractHugeMushroomFeature.class)
public abstract class HugeMushroomClearingMixin {
    @Inject(method = "place(Lnet/minecraft/world/level/levelgen/feature/FeaturePlaceContext;)Z", at = @At("HEAD"), cancellable = true)
    private void grandatlas$clearing(FeaturePlaceContext<HugeMushroomFeatureConfiguration> context, CallbackInfoReturnable<Boolean> cir) {
        if (Dressing.keepsClear(context.level(), context.origin())) cir.setReturnValue(false);
    }
}
