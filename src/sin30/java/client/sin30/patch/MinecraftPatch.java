package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import asm.patchify.annotation.Slice;
import asm.patchify.annotation.Transform;
import asm.patchify.annotation.WrapInvoke;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import client.sin30.ClientBase;
import client.sin30.Sin30Client;
import client.sin30.asm.Invocation;
import client.sin30.event.impl.DisconnectEvent;
import client.sin30.event.impl.PostMotionEvent;
import client.sin30.event.impl.PreMotionEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.render.Renderer;
import client.sin30.modules.impl.render.FPSEdit;
import client.sin30.modules.impl.render.FreeCam;
import client.sin30.modules.impl.movement.ClickTp;
import client.sin30.modules.impl.movement.NoSlow;
import client.sin30.modules.impl.world.PacketBreak;

@Patch(Minecraft.class)
public class MinecraftPatch {
    public static volatile boolean initialized = false;
    private static HitResult savedHitResult;
    private static boolean packetBreakHitReplaced;

    public static void markInitialized() {
        initialized = true;
    }

    @Inject(method = "getFps", desc = "()I", at = @At(At.Type.TAIL))
    public static void onGetFps(Minecraft minecraft, CallbackInfo callbackInfo) {
        FPSEdit fpsEdit = FPSEdit.INSTANCE;
        if (fpsEdit != null && fpsEdit.isEnabled()) {
            callbackInfo.result = fpsEdit.getDisplayedFps(((Number) callbackInfo.result).intValue());
        }
    }

    /**
     * The vanilla F3 text is built from Minecraft's private static {@code fps}
     * cache, not from {@code getFps()}. Redirect that cache write so the
     * generated debug string and every cache reader see the same sampled value.
     */
    @Transform(method = "runTick", desc = "(Z)V")
    public static void transformFpsCache(MethodNode methodNode) {
        String minecraftOwner = Type.getInternalName(Minecraft.class);
        String fpsField = client.sin30.asm.Bootstrap.remapField(minecraftOwner, "fps");
        int replacements = 0;
        for (var node : methodNode.instructions.toArray()) {
            if (!(node instanceof FieldInsnNode field) || field.getOpcode() != Opcodes.PUTSTATIC
                    || !(field.name.equals(fpsField) || field.name.equals("fps") || field.name.equals("f_91021_"))
                    || !field.desc.equals("I")) continue;
            InsnList hook = new InsnList();
            hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC, Type.getInternalName(FPSEdit.class),
                    "hookFpsValue", "(I)I", false));
            methodNode.instructions.insertBefore(field, hook);
            replacements++;
        }
        ClientBase.logger.info("FPSEdit cache redirect applied to {} fps assignment site(s)", replacements);
    }

    @Inject(method = "startAttack", desc = "()Z", at = @At(At.Type.HEAD))
    public static void onStartAttack(Minecraft minecraft, CallbackInfo callbackInfo) {
        if (!Sin30Client.isReady()) return;
        savedHitResult = null;
        packetBreakHitReplaced = false;
        if (FreeCam.shouldBlockInteraction()) {
            callbackInfo.result = false;
            callbackInfo.cancel();
            return;
        }
        if (FreeCam.shouldPrepareInteraction()) FreeCam.prepareCameraInteraction();
        if (ClickTp.INSTANCE != null && ClickTp.INSTANCE.handleAttackClick()) {
            FreeCam.finishCameraInteraction(); callbackInfo.result = false; callbackInfo.cancel(); return;
        }
        var displace = client.sin30.modules.impl.combat.Displace.INSTANCE;
        if (displace != null && displace.isEnabled() && displace.interceptVanillaAttack()) {
            FreeCam.finishCameraInteraction();
            callbackInfo.result = false;
            callbackInfo.cancel();
            return;
        }
        PacketBreak packetBreak = PacketBreak.INSTANCE;
        if (packetBreak != null && packetBreak.isEnabled()) {
            BlockHitResult realHit = packetBreak.clientViewBlockHit();
            if (realHit != null) {
                savedHitResult = minecraft.hitResult;
                minecraft.hitResult = realHit;
                packetBreakHitReplaced = true;
            }
        }
    }

    @Inject(method = "startAttack", desc = "()Z", at = @At(At.Type.TAIL))
    public static void onStartAttackPost(Minecraft minecraft, CallbackInfo callbackInfo) {
        if (packetBreakHitReplaced) {
            minecraft.hitResult = savedHitResult;
            savedHitResult = null;
            packetBreakHitReplaced = false;
        }
        FreeCam.finishCameraInteraction();
    }

    @Inject(method = "continueAttack", desc = "(Z)V", at = @At(At.Type.HEAD))
    public static void onContinueAttack(Minecraft minecraft, boolean attacking, CallbackInfo callbackInfo) {
        if (!Sin30Client.isReady()) return;
        if (FreeCam.shouldBlockInteraction()) {
            callbackInfo.cancel();
            return;
        }
        if (ClickTp.isClickTeleportActive()) { callbackInfo.cancel(); return; }
        if (attacking && FreeCam.shouldPrepareInteraction()) FreeCam.prepareCameraInteraction();
    }

    @Inject(method = "continueAttack", desc = "(Z)V", at = @At(At.Type.TAIL))
    public static void onContinueAttackPost(Minecraft minecraft, boolean attacking, CallbackInfo callbackInfo) {
        FreeCam.finishCameraInteraction();
    }

    @Inject(method = "tick", desc = "()V")
    public static void onTick(Minecraft minecraft, CallbackInfo callbackInfo) {
        initialized = true;
        Sin30Client.tick(minecraft);
        if (Sin30Client.isReady()) ClientPacketListenerPatch.flushPositionNotice();
    }

    @Inject(method = "tick", desc = "()V", at = @At(At.Type.TAIL))
    public static void onTickPost(Minecraft minecraft, CallbackInfo callbackInfo) throws Throwable {
        if (Sin30Client.isReady()) {
            Sin30Client.instance.getEventBus().call(new PostMotionEvent());
        }
    }

    @Inject(method = "close", desc = "()V", at = @At(At.Type.HEAD))
    public static void onClose(Minecraft minecraft, CallbackInfo callbackInfo) {
        if (Sin30Client.getInstance() != null) Sin30Client.getInstance().shutdown();
    }

    @Inject(method = "setLevel", desc = "(Lnet/minecraft/client/multiplayer/ClientLevel;)V")
    public static void onSetLevel(ClientLevel level, CallbackInfo callbackInfo) {
        if (Sin30Client.getInstance() != null && ClientBase.mc.level != level) {
            Sin30Client.getInstance().getEventBus().call(new DisconnectEvent());
            Sin30Client.getInstance().getEventBus().call(new client.sin30.event.impl.WorldChangeEvent());
            ClientBase.delayPackets.clear();
            client.sin30.utils.misc.PacketUtil.queuedPackets.clear();
            ConnectionPatch.clearConnectionState();
            LocalPlayerPatch.clearMotionState();
            Sin30Client.getInstance().resetRenderResources();
        }
    }

    @Inject(
            method = "handleKeybinds",
            desc = "()V",
            at = @At(value = At.Type.BEFORE_INVOKE, method = "net/minecraft/client/player/LocalPlayer/isUsingItem", desc = "()Z"),
            slice = @Slice(startIndex = 1, endIndex = 1)
    )
    public static void onHandleKeybinds(Minecraft minecraft, CallbackInfo callbackInfo) {
        if (Sin30Client.isReady()) {
            PreMotionEvent event = new PreMotionEvent();
            Sin30Client.getInstance().getEventBus().call(event);
            if (event.isCancelled()) {
                callbackInfo.cancel();
            }
        }
    }

    private static net.minecraft.world.phys.HitResult noSlowSavedHit;
    @Inject(method = "startUseItem", desc = "()V", at = @At(At.Type.HEAD))
    public static void onStartUseItemPre(Minecraft minecraft, CallbackInfo callbackInfo) {
        if (!Sin30Client.isReady()) return;
        if (FreeCam.shouldBlockInteraction()) {
            callbackInfo.cancel();
            return;
        }
        if (NoSlow.shouldCancelAttackReduceStartUse(minecraft)) { callbackInfo.cancel(); return; }
        if (FreeCam.shouldPrepareInteraction()) FreeCam.prepareCameraInteraction();
        noSlowSavedHit = null;
        if (NoSlow.shouldBypassBlockInteraction(minecraft)) {
            noSlowSavedHit = minecraft.hitResult;
            var location = noSlowSavedHit.getLocation();
            minecraft.hitResult = net.minecraft.world.phys.BlockHitResult.miss(location,
                    net.minecraft.core.Direction.DOWN, net.minecraft.core.BlockPos.containing(location));
        }
    }

    @Inject(method = "startUseItem", desc = "()V", at = @At(At.Type.TAIL))
    public static void onStartUseItemPost(Minecraft minecraft, CallbackInfo callbackInfo) {
        if (noSlowSavedHit != null) { minecraft.hitResult = noSlowSavedHit; noSlowSavedHit = null; }
        FreeCam.finishCameraInteraction();
    }



    @Inject(method = "resizeDisplay", desc = "()V", at = @At(At.Type.TAIL))
    public static void onResizeDisplay(Minecraft minecraft, CallbackInfo callbackInfo) {
        Renderer.setGuiScaleVerified((float) minecraft.getWindow().getGuiScale());
    }
}
