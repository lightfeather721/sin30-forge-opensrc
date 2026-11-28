package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import client.sin30.hud.HudRenderer;
import client.sin30.Sin30Client;
import client.sin30.event.impl.GlRenderEvent;
import client.sin30.event.impl.Render2DEvent;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import client.sin30.render.Renderer;
import client.sin30.utils.render.RenderUtil;

@Patch(GameRenderer.class)
public final class GameRendererPatch {
    private static long lastHudFrameId = Long.MIN_VALUE;

    static boolean claimHudFrame(long nanoTime) {
        if (lastHudFrameId == nanoTime) return false;
        lastHudFrameId = nanoTime;
        return true;
    }

    public static void resetHudFrameGate() {
        lastHudFrameId = Long.MIN_VALUE;
    }

    @Inject(method = "render", desc = "(FJZ)V", at = @At(At.Type.HEAD))
    public static void onFrameStart(GameRenderer renderer, float partialTick, long nanoTime,
                                    boolean renderLevel, CallbackInfo ci) {
        client.sin30.gui.panel.PanelClickGui.beginFrame();
    }

    @Inject(method = "renderItemInHand", desc = "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/Camera;F)V", at = @At(At.Type.HEAD))
    public static void onRenderHand(GameRenderer renderer, com.mojang.blaze3d.vertex.PoseStack pose,
                                    net.minecraft.client.Camera camera, float partialTick, CallbackInfo ci) {
        if (client.sin30.gui.panel.PanelClickGui.detached()) ci.cancel();
    }

    @Inject(method = "render", desc = "(FJZ)V",
            at = @At(value = At.Type.AFTER_INVOKE,
                    method = "net/minecraft/client/gui/Gui/render",
                    desc = "(Lnet/minecraft/client/gui/GuiGraphics;F)V"))
    public static void onRender(GameRenderer renderer, float partialTick, long nanoTime,
            boolean renderLevel, CallbackInfo ci) {
        if (!claimHudFrame(nanoTime)) return;
        GuiGraphics graphics = new GuiGraphics(renderer.getMinecraft(),
                renderer.getMinecraft().renderBuffers().bufferSource());
        if (!Sin30Client.isReady()) {
            graphics.flush();
            return;
        }
        Render2DEvent event = new Render2DEvent(graphics.pose(), graphics, partialTick);
        RenderUtil.beginBlurFrame(nanoTime);
        try {
            // Keep the HUD and the module Render2D bus on one post-vanilla pass.
            // A second hook at the same Gui.render call used to draw every HUD
            // widget twice and paid the blur/framebuffer cost twice.
            HudRenderer.render(graphics);
            Sin30Client.getInstance().getEventBus().call(event);
            graphics.pose().pushPose();
            try {
                Renderer.render(graphics, glEvent -> {
                    GlRenderEvent glRender = new GlRenderEvent(graphics, graphics.pose(), glEvent);
                    Sin30Client.getInstance().getEventBus().call(glRender);
                });
            } finally {
                graphics.pose().popPose();
            }
        } finally {
            graphics.flush();
            RenderUtil.endBlurFrame();
        }
    }
}
