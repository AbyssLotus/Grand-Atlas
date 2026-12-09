package com.seaweed.grandatlas.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The deep's darkness over a shader pack's finished frame (client/DeepDarkPass): right after the level is
 * drawn (the pack's final pass included), before the HUD and screens.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V", shift = At.Shift.AFTER))
    private void grandatlas$deepDark(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        com.seaweed.grandatlas.client.DeepDarkPass.apply();
    }
}
