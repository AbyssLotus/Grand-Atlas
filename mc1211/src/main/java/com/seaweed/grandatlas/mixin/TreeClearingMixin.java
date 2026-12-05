package com.seaweed.grandatlas.mixin;

import com.seaweed.grandatlas.world.region.dress.Dressing;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.trunkplacers.DarkOakTrunkPlacer;
import net.minecraft.world.level.levelgen.feature.trunkplacers.FancyTrunkPlacer;
import net.minecraft.world.level.levelgen.feature.trunkplacers.ForkingTrunkPlacer;
import net.minecraft.world.level.levelgen.feature.trunkplacers.GiantTrunkPlacer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Trees keep out of a region's clearing (docs/REGIONS.md): no oak growing through the campfire. */
@Mixin(TreeFeature.class)
public abstract class TreeClearingMixin {
    @Inject(method = "place(Lnet/minecraft/world/level/levelgen/feature/FeaturePlaceContext;)Z", at = @At("HEAD"), cancellable = true)
    private void grandatlas$clearing(FeaturePlaceContext<TreeConfiguration> context, CallbackInfoReturnable<Boolean> cir) {
        if (Dressing.keepsClear(context.level(), context.origin(), crown(context.config()))) cir.setReturnValue(false);
    }

    /** How far the crown spreads from the trunk: the big two-by-two trees reach much further. */
    private static int crown(TreeConfiguration config) {
        var trunk = config.trunkPlacer;
        if (trunk instanceof GiantTrunkPlacer || trunk instanceof DarkOakTrunkPlacer) return 7;
        if (trunk instanceof FancyTrunkPlacer || trunk instanceof ForkingTrunkPlacer) return 5;
        return 3;
    }
}
