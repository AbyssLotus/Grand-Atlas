package com.seaweed.grandatlas.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * The deep's darkness (client/DeepDark) under a shader pack. Packs light the world themselves, from each
 * block's light level plus a glow of their own that never reaches zero, so the vanilla lightmap the
 * darkness works through never reaches them; and none of the packs checked (Lumina, Hysteria, Insanity,
 * I Like Vanilla, 2026-12-09) reads the Brightness uniform the older fix turns down (compat/IrisDeepDarkMixin).
 *
 * <p>So the finished frame is darkened instead, after the pack's last pass and before the HUD
 * (mixin/GameRendererMixin): dim pixels go to black, bright ones (torchlight, lava, glowing blocks,
 * dynamic lights) stay (shaders/core/deep_dark_post.fsh). Only while a pack is in use: without one the
 * lightmap already does it. Same strength as the lightmap's: nothing above y -64, all of it from -110.
 *
 * <p>Skylight: the lightmap keeps any block the sky reaches lit (it goes by the higher of sky and block
 * light), so a great rift open to the sky stays daylit at its foot. A frame has no light levels, so here
 * the sky light where the camera stands decides ({@link DeepDark#openSky}): under open sky the pass fades
 * out, in a cave it is full.
 */
public final class DeepDarkPass {
    private DeepDarkPass() {}

    private static ShaderInstance shader;
    private static TextureTarget copy;
    /** IrisApi.getInstance().isShaderPackInUse(), or null without Iris. */
    private static final MethodHandle PACK_IN_USE = irisPackInUse();

    public static void register(RegisterShadersEvent e) {
        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("grandatlas", "deep_dark_post"),
                    DefaultVertexFormat.POSITION), s -> shader = s);
        } catch (java.io.IOException ex) {
            com.seaweed.grandatlas.GrandAtlas.LOG.error("Grand Atlas: couldn't load the deep darkness shader", ex);
        }
    }

    /** Called once the level (and the pack's final pass) is drawn, before the HUD. */
    public static void apply() {
        if (shader == null || !packInUse()) return;
        float s = DeepDark.strength() * (1 - DeepDark.openSky());
        if (s <= 0.002f) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        int w = main.width, h = main.height;
        if (copy == null) copy = new TextureTarget(w, h, false, Minecraft.ON_OSX);
        else if (copy.width != w || copy.height != h) copy.resize(w, h, Minecraft.ON_OSX);

        // The frame as the pack left it, copied out to read from while the main target is drawn over.
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

        main.bindWrite(true);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();
        RenderSystem.colorMask(true, true, true, true);
        shader.setSampler("DiffuseSampler", copy.getColorTextureId());
        shader.safeGetUniform("Strength").set(s);
        RenderSystem.setShader(() -> shader);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        b.addVertex(-1, -1, 0);
        b.addVertex(1, -1, 0);
        b.addVertex(1, 1, 0);
        b.addVertex(-1, 1, 0);
        BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    private static boolean packInUse() {
        if (PACK_IN_USE == null) return false;
        try {
            return (boolean) PACK_IN_USE.invoke();
        } catch (Throwable t) {
            return false;
        }
    }

    private static MethodHandle irisPackInUse() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            MethodHandles.Lookup l = MethodHandles.publicLookup();
            Object instance = l.findStatic(api, "getInstance", MethodType.methodType(api)).invoke();
            return l.findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class)).bindTo(instance);
        } catch (Throwable t) {
            return null; // no Iris
        }
    }
}
