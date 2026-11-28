package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import asm.patchify.annotation.WrapInvoke;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import client.sin30.ClientBase;
import client.sin30.Sin30Client;
import client.sin30.asm.Invocation;
import client.sin30.event.impl.UpdateHeldItemEvent;
import client.sin30.modules.impl.render.FreeCam;
import client.sin30.modules.impl.render.NoAttackCooldown;
import client.sin30.modules.impl.render.OldHitting;
import client.sin30.modules.impl.render.OrbitParticles;
import net.minecraft.world.entity.LivingEntity;





@Patch(ItemInHandRenderer.class)
public class ItemInHandRendererPatch {
    @Inject(method = "renderItem",
            desc = "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(At.Type.TAIL))
    public static void captureOrbitBlade(ItemInHandRenderer renderer, LivingEntity owner, ItemStack stack,
            ItemDisplayContext context, boolean leftHand, PoseStack poses, MultiBufferSource buffers,
            int light, CallbackInfo callback) {
        if (Sin30Client.isReady()) OrbitParticles.captureBlade(owner, stack, context, leftHand, poses);
    }

    @Inject(method = "renderHandsWithItems",
            desc = "(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/player/LocalPlayer;I)V",
            at = @At(At.Type.TAIL))
    public static void drawOrbitHand(ItemInHandRenderer renderer, float partialTick, PoseStack poses,
            MultiBufferSource.BufferSource buffers, LocalPlayer player, int light, CallbackInfo callback) {
        if (Sin30Client.isReady()) OrbitParticles.finishHands();
    }

    @WrapInvoke(
            method = "tick",
            desc = "()V",
            target = "net/minecraft/client/player/LocalPlayer/getAttackStrengthScale",
            targetDesc = "(F)F"
    )
    public static float onAttackStrengthForHandHeight(
            ItemInHandRenderer renderer,
            Invocation<ItemInHandRenderer, Float> original) throws Exception {
        if (Sin30Client.isReady() && NoAttackCooldown.INSTANCE != null && NoAttackCooldown.INSTANCE.isEnabled()) return 1.0f;
        return original.call();
    }

    @WrapInvoke(
            method = "tick",
            desc = "()V",
            target = "net/minecraft/world/entity/LivingEntity/getMainHandItem",
            targetDesc = "()Lnet/minecraft/world/item/ItemStack;"
    )
    public static ItemStack onGetMainHandItem(ItemInHandRenderer renderer, Invocation<ItemInHandRenderer, ItemStack> original) {
        UpdateHeldItemEvent event = new UpdateHeldItemEvent(InteractionHand.MAIN_HAND, ClientBase.mc.player.getMainHandItem());
        if (Sin30Client.isReady()) {
            Sin30Client.getInstance().getEventBus().call(event);
        }
        return event.getItemStack();
    }

    @Inject(
            method = "renderArmWithItem",
            desc = "(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(At.Type.HEAD)
    )
    public static void onRenderArmWithItem(
            ItemInHandRenderer renderer,
            AbstractClientPlayer player,
            float partialTicks,
            float pitch,
            InteractionHand hand,
            float swingProgress,
            ItemStack stack,
            float equippedProgress,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            CallbackInfo callbackInfo) {
        if (!Sin30Client.isReady()) return;
        if (!FreeCam.shouldRenderHand()) {
            callbackInfo.cancel();
            return;
        }
        if (OldHitting.INSTANCE == null || !OldHitting.INSTANCE.isEnabled()
                || hand != InteractionHand.MAIN_HAND || !(stack.getItem() instanceof SwordItem)
                || (!(ClientBase.mc.options.keyUse.isDown() && player.getOffhandItem().isEmpty())
                    && !OldHitting.INSTANCE.isKillAuraAttacking())) return;
        callbackInfo.cancel();
        poseStack.pushPose();
        try {
            OldHitting.INSTANCE.applyHitAnimation(poseStack, swingProgress, player.getMainArm(), equippedProgress);
            boolean rightHand = player.getMainArm() == HumanoidArm.RIGHT;
            renderer.renderItem(player, stack,
                    rightHand ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND,
                    !rightHand, poseStack, bufferSource, packedLight);
        } finally {
            poseStack.popPose();
        }
    }

}
