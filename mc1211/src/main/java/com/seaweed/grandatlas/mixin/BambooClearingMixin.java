package com.seaweed.grandatlas.mixin;

import com.seaweed.grandatlas.world.region.dress.Dressing;
import net.minecraft.world.level.levelgen.feature.BambooFeature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.ProbabilityFeatureConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Bamboo keeps out of a region's clearing and a Yappling village (with the podzol it lays round it, up to
 * four blocks out): in a bamboo jungle it grew up through the village tower and over its stairs.
 */
@Mixin(BambooFeature.class)
public abstract class BambooClearingMixin {
    @Inject(method = "place(Lnet/minecraft/world/level/levelgen/feature/FeaturePlaceContext;)Z", at = @At("HEAD"), cancellable = true)
    private void grandatlas$clearing(FeaturePlaceContext<ProbabilityFeatureConfiguration> context, CallbackInfoReturnable<Boolean> cir) {
        if (Dressing.keepsClear(context.level(), context.origin(), 4)) cir.setReturnValue(false);
    }
}
