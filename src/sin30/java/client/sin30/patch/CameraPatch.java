package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.material.FogType;
import client.sin30.Sin30Client;
import client.sin30.modules.impl.render.FreeCam;
import client.sin30.modules.impl.render.NoCamClip;

@Patch(Camera.class)
public final class CameraPatch {
    @Inject(
            method = "setup",
            desc = "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V",
            at = @At(At.Type.TAIL)
    )
    public static void onSetup(Camera camera, BlockGetter level, Entity entity,
                               boolean detached, boolean mirror, float partialTick,
                               CallbackInfo callbackInfo) {
        if (Sin30Client.isReady()) FreeCam.applyCameraTransform(camera, entity, partialTick);
        client.sin30.gui.panel.PanelClickGui.applyCamera(camera, entity, partialTick);
    }

    @Inject(method = "isDetached", desc = "()Z", at = @At(At.Type.HEAD))
    public static void onIsDetached(Camera camera, CallbackInfo ci) {
        if (client.sin30.gui.panel.PanelClickGui.detached()) { ci.result = true; ci.cancel(); }
    }

    @Inject(method = "getMaxZoom", desc = "(D)D", at = @At(At.Type.HEAD))
    public static void onGetMaxZoom(Camera camera, double desiredDistance, CallbackInfo callbackInfo) {
        if (Sin30Client.isReady() && NoCamClip.INSTANCE != null && NoCamClip.INSTANCE.isEnabled()) {
            callbackInfo.result = desiredDistance;
            callbackInfo.cancel();
        }
    }

    @Inject(method = "getFluidInCamera", desc = "()Lnet/minecraft/world/level/material/FogType;", at = @At(At.Type.HEAD))
    public static void onGetFluidInCamera(Camera camera, CallbackInfo callbackInfo) {
        if (Sin30Client.isReady() && FreeCam.shouldHideSubmersionFog()) {
            callbackInfo.result = FogType.NONE;
            callbackInfo.cancel();
        }
    }
}
