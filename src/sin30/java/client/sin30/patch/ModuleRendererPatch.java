package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.LivingEntity;
import client.sin30.Sin30Client;
import client.sin30.event.impl.WorldOverlay2DEvent;
import client.sin30.modules.impl.render.FreeCam;
import client.sin30.modules.impl.render.FullBright;
import client.sin30.modules.impl.render.NoFov;
import client.sin30.modules.impl.render.NoHurtCam;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import client.sin30.utils.render.RenderUtil;





@Patch(GameRenderer.class)
public class ModuleRendererPatch {
    @Inject(method = "pick", desc = "(F)V", at = @At(At.Type.TAIL))
    public static void onPick(GameRenderer gameRenderer, float partialTick, CallbackInfo callbackInfo) {
        if (Sin30Client.isReady()) FreeCam.updateCrosshairTarget(partialTick);
    }

    @Inject(method = "getNightVisionScale", desc = "(Lnet/minecraft/world/entity/LivingEntity;F)F", at = @At(At.Type.HEAD))
    public static void onGetNightVisionScale(LivingEntity entity, float partial, CallbackInfo callbackInfo) {
        if (FreeCam.shouldUseFullBrightness()) {
            callbackInfo.result = 1.0f;
            callbackInfo.cancel();
        } else if (FullBright.INSTANCE != null && FullBright.INSTANCE.isEnabled()) {
            callbackInfo.result = FullBright.INSTANCE.brightnessSetting.getValue().floatValue() / 100.0f;
            callbackInfo.cancel();
        }
    }

    @Inject(method = "bobHurt", desc = "(Lcom/mojang/blaze3d/vertex/PoseStack;F)V", at = @At(At.Type.HEAD))
    public static void onBobHurt(GameRenderer gameRenderer, PoseStack poseStack, float partial, CallbackInfo callbackInfo) {
        if (Sin30Client.isReady() && NoHurtCam.INSTANCE != null && NoHurtCam.INSTANCE.isEnabled()) {
            callbackInfo.cancel();
        }
    }

    @Inject(method = "getFov", desc = "(Lnet/minecraft/client/Camera;FZ)D", at = @At(At.Type.TAIL))
    public static void onGetFov(GameRenderer gameRenderer, Camera camera, float tickDelta,
                                boolean changingFov, CallbackInfo callbackInfo) {
        if (!changingFov || !Sin30Client.isReady() || NoFov.INSTANCE == null || !NoFov.INSTANCE.isEnabled()) return;
        if (gameRenderer.getMinecraft().screen == null
                && InputConstants.isKeyDown(gameRenderer.getMinecraft().getWindow().getWindow(), GLFW.GLFW_KEY_C)) return;
        callbackInfo.result = NoFov.INSTANCE.getDisplayedFov(
                ((Number) callbackInfo.result).doubleValue(), gameRenderer.getMinecraft().options.fov().get());
    }

    @Inject(
            method = "render",
            desc = "(FJZ)V",
            at = @At(value = At.Type.BEFORE_INVOKE, method = "net/minecraft/client/gui/Gui/render", desc = "(Lnet/minecraft/client/gui/GuiGraphics;F)V")
    )
    public static void onRenderWorldOverlays(GameRenderer gameRenderer, float partialTick, long nanoTime,
                                             boolean renderLevel, CallbackInfo callbackInfo) {
        if (!Sin30Client.isReady()) return;
        GuiGraphics graphics = new GuiGraphics(gameRenderer.getMinecraft(), gameRenderer.getMinecraft().renderBuffers().bufferSource());
        RenderUtil.beginBlurFrame(nanoTime);
        try {
            Sin30Client.getInstance().getEventBus().call(
                    new WorldOverlay2DEvent(graphics.pose(), graphics, partialTick));
        } finally {
            // Commit item/text buffers before vanilla starts its HUD pass;
            // otherwise batched item icons could flush later and cover ESP/HUD.
            graphics.flush();
            RenderUtil.endBlurFrame();
        }
    }
}
