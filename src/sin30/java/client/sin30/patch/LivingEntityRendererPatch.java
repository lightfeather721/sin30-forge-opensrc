package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import asm.patchify.annotation.Slice;
import asm.patchify.annotation.WrapInvoke;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import client.sin30.ClientBase;
import client.sin30.Sin30Client;
import client.sin30.asm.Invocation;
import client.sin30.event.impl.RenderEntityEvent;
import client.sin30.event.impl.RotationAnimationEvent;

@Patch(LivingEntityRenderer.class)
public class LivingEntityRendererPatch {
    @WrapInvoke(method = "render",
            desc = "(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            target = "net/minecraft/util/Mth/rotLerp", targetDesc = "(FFF)F",
            slice = @Slice(startIndex = 1, endIndex = 1))
    public static float onPanelBodyYaw(LivingEntityRenderer<?, ?> renderer, LivingEntity entity,
            float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource,
            int packedLight, Invocation<Object, Float> original) throws Exception {
        float normal = original.call();
        return client.sin30.gui.panel.PanelClickGui.posing(entity)
                ? Mth.rotLerp(client.sin30.gui.panel.PanelClickGui.cameraWeight(), normal,
                    client.sin30.gui.panel.PanelClickGui.avatarYaw(true)) : normal;
    }
    @Inject(method = "shouldShowName", desc = "(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At(At.Type.HEAD))
    public static void onName(LivingEntityRenderer<?, ?> renderer, LivingEntity entity, CallbackInfo ci) {
        var module = client.sin30.modules.impl.render.GlowESP.active();
        if (client.sin30.render.esp.EntitySilhouette.capturing || client.sin30.render.esp.EntitySilhouette.previewing
                || (module != null && module.names.getValue() && entity instanceof net.minecraft.world.entity.player.Player player
                    && module.playerInfoTarget(player))) {
            ci.result = false; ci.cancel();
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Inject(method = "getRenderType", desc = "(Lnet/minecraft/world/entity/LivingEntity;ZZZ)Lnet/minecraft/client/renderer/RenderType;", at = @At(At.Type.HEAD))
    public static void onMaskType(LivingEntityRenderer renderer, LivingEntity entity, boolean visible, boolean translucent,
                                  boolean glowing, CallbackInfo ci) {
        if (client.sin30.render.esp.EntitySilhouette.capturing) {
            ci.result = net.minecraft.client.renderer.RenderType.outline(renderer.getTextureLocation(entity)); ci.cancel();
        }
    }
    @Inject(
            method = "render",
            desc = "(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(At.Type.HEAD)
    )
    public static void onRenderPre(
            LivingEntityRenderer<?, ?> renderer, LivingEntity entity, float yaw, float partialTick,
            PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, CallbackInfo callbackInfo) {
        if (!Sin30Client.isReady()) return;
        RenderEntityEvent.Post pre = new RenderEntityEvent.Post(renderer, entity, poseStack, bufferSource, partialTick, packedLight);
        Sin30Client.getInstance().getEventBus().call(pre);
        if (pre.isCancelled()) {
            callbackInfo.cancel();
        }
    }

    @Inject(
            method = "render",
            desc = "(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(At.Type.TAIL)
    )
    public static void onRenderPost(
            LivingEntityRenderer<?, ?> renderer, LivingEntity entity, float yaw, float partialTick,
            PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, CallbackInfo callbackInfo) {
        if (!Sin30Client.isReady()) return;
        RenderEntityEvent.Pre post = new RenderEntityEvent.Pre(renderer, entity, poseStack, bufferSource, partialTick, packedLight);
        Sin30Client.getInstance().getEventBus().call(post);
    }

    
    
    
    
    
    
    @WrapInvoke(
            method = "render",
            desc = "(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            target = "net/minecraft/util/Mth/rotLerp",
            targetDesc = "(FFF)F",
            slice = @Slice(startIndex = 2, endIndex = 2)
    )
    public static float onRenderHeadYawLerp(
            LivingEntityRenderer<?, ?> renderer, LivingEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
            Invocation<Object, Float> original) throws Exception {
        float delta = (Float) original.args().get(0);
        float start = (Float) original.args().get(1);
        float end   = (Float) original.args().get(2);
        RotationAnimationEvent event = new RotationAnimationEvent(end, start, 0.0f, 0.0f);
        if (Sin30Client.isReady() && entity == ClientBase.mc.player) {
            Sin30Client.getInstance().getEventBus().call(event);
        }
        float normal = Mth.rotLerp(delta, event.getLastYaw(), event.getYaw());
        return client.sin30.gui.panel.PanelClickGui.posing(entity)
                ? Mth.rotLerp(client.sin30.gui.panel.PanelClickGui.cameraWeight(), normal,
                    client.sin30.gui.panel.PanelClickGui.avatarYaw(false)) : normal;
    }

    
    
    
    
    @WrapInvoke(
            method = "render",
            desc = "(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            target = "net/minecraft/util/Mth/lerp",
            targetDesc = "(FFF)F",
            slice = @Slice(startIndex = 1, endIndex = 1)
    )
    public static float onRenderPitchLerp(
            LivingEntityRenderer<?, ?> renderer, LivingEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
            Invocation<Object, Float> original) throws Exception {
        float delta = (Float) original.args().get(0);
        float start = (Float) original.args().get(1);
        float end   = (Float) original.args().get(2);
        RotationAnimationEvent event = new RotationAnimationEvent(0.0f, 0.0f, end, start);
        if (Sin30Client.isReady() && entity == ClientBase.mc.player) {
            Sin30Client.getInstance().getEventBus().call(event);
        }
        float normal = Mth.lerp(delta, event.getLastPitch(), event.getPitch());
        return client.sin30.gui.panel.PanelClickGui.posing(entity)
                ? Mth.lerp(client.sin30.gui.panel.PanelClickGui.cameraWeight(), normal,
                    client.sin30.gui.panel.PanelClickGui.avatarPitch()) : normal;
    }
}
