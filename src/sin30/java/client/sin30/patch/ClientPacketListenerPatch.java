package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.world.entity.RelativeMovement;
import client.sin30.Sin30Client;
import client.sin30.ClientBase;
import client.sin30.utils.misc.ChatUtil;
import client.sin30.modules.impl.world.GrimDisabler;
import client.sin30.modules.impl.movement.ClickTp;
import client.sin30.modules.impl.player.NoRotate;

@Patch(ClientPacketListener.class)
public final class ClientPacketListenerPatch {
    private static PositionNotice pendingPosition;
    private static ClientPacketListener pendingListener;
    private static int pendingPositionCount;
    private static PositionNotice displayedPosition;
    private static ClientPacketListener displayedListener;
    private static int displayedPositionCount;
    private static Component displayedMessage;
    private record PositionNotice(double x, double y, double z, float yaw, float pitch,
                                  int id, int flags, boolean reachEligible) {
        static PositionNotice from(ClientboundPlayerPositionPacket packet, boolean reachEligible) {
            return new PositionNotice(packet.getX(), packet.getY(), packet.getZ(), packet.getYRot(),
                    packet.getXRot(), packet.getId(), RelativeMovement.pack(packet.getRelativeArguments()),
                    reachEligible);
        }

        boolean samePositionPayload(PositionNotice other) {
            return other != null
                    && Double.compare(this.x, other.x) == 0
                    && Double.compare(this.y, other.y) == 0
                    && Double.compare(this.z, other.z) == 0
                    && Float.compare(this.yaw, other.yaw) == 0;
        }

        PositionNotice mergeEligibility(PositionNotice other) {
            return new PositionNotice(this.x, this.y, this.z, this.yaw, this.pitch,
                    this.id, this.flags, this.reachEligible || other.reachEligible);
        }
    }

    @Inject(
            method = "handlePing",
            desc = "(Lnet/minecraft/network/protocol/game/ClientboundPingPacket;)V",
            at = @At(At.Type.HEAD)
    )
    public static void onHandlePing(ClientPacketListener listener, ClientboundPingPacket packet,
                                     CallbackInfo callbackInfo) {
        if (Sin30Client.isReady() && ClientBase.mc != null && ClientBase.mc.isSameThread()
                && GrimDisabler.holdWorldSyncPing(packet)) callbackInfo.cancel();
    }

    @Inject(
            method = "handleMovePlayer",
            desc = "(Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;)V",
            at = @At(At.Type.HEAD)
    )
    public static void onHandleMovePlayer(ClientPacketListener listener,
                                          ClientboundPlayerPositionPacket packet,
                                          CallbackInfo callbackInfo) {
        // HEAD runs first on Netty, then again after vanilla schedules the packet.
        if (!Sin30Client.isReady() || ClientBase.mc == null || !ClientBase.mc.isSameThread()
                || listener != ClientBase.mc.getConnection() || packet == null) return;
        // Preserve the original ReachDisabler notice eligibility: non-negative teleport IDs.
        queuePositionNotice(listener, PositionNotice.from(packet, GrimDisabler.canPositionTrigger(packet)));
        if (GrimDisabler.shouldIgnoreIncomingPosition(packet)) {
            GrimDisabler.recordIgnoredIncomingPosition(packet);
            callbackInfo.cancel();
            return;
        }
        if (ClickTp.handleServerPosition(packet)) { callbackInfo.cancel(); return; }
        if (GrimDisabler.shouldCancelIncoming(packet)) {
            callbackInfo.cancel();
            return;
        }
        ConnectionPatch.beginPositionCorrection(packet);
        NoRotate.beforePosition(listener);
    }

    @Inject(
            method = "handleMovePlayer",
            desc = "(Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;)V",
            at = @At(At.Type.TAIL)
    )
    public static void onHandleMovePlayerTail(ClientPacketListener listener,
                                              ClientboundPlayerPositionPacket packet,
                                              CallbackInfo callbackInfo) {
        if (!Sin30Client.isReady() || ClientBase.mc == null || !ClientBase.mc.isSameThread()) return;
        NoRotate.afterPosition(listener);
        GrimDisabler.onPositionApplied();
    }

    /** Updates a consecutive Position run, including repeats across client ticks. */
    public static void flushPositionNotice() {
        if (ClientBase.mc == null || ClientBase.mc.player == null
                || displayedListener != ClientBase.mc.getConnection()) {
            displayedPosition = null;
            displayedListener = null;
            displayedPositionCount = 0;
            displayedMessage = null;
        }
        if (pendingPosition == null) return;
        PositionNotice position = pendingPosition;
        PositionNotice batchPosition = position;
        int count = pendingPositionCount;
        ClientPacketListener listener = pendingListener;
        pendingPosition = null;
        pendingPositionCount = 0;
        pendingListener = null;
        if (ClientBase.mc == null || ClientBase.mc.player == null
                || listener != ClientBase.mc.getConnection()) return;

        boolean repeated = listener == displayedListener && position.samePositionPayload(displayedPosition);
        int total = repeated ? displayedPositionCount + count : count;
        if (repeated) position = position.mergeEligibility(displayedPosition);
        MutableComponent line = formatPositionNotice(position, total);
        // Replace the stored chat entry so wrapped lines are rebuilt together
        // and a repeat arriving on a later tick does not add a second message.
        if (!repeated || !ChatUtil.replaceMessage(displayedMessage, line)) {
            total = count;
            position = batchPosition;
            line = formatPositionNotice(position, total);
            ChatUtil.addMessage(line);
        }
        displayedPosition = position;
        displayedListener = listener;
        displayedPositionCount = total;
        displayedMessage = line;
    }

    private static MutableComponent formatPositionNotice(PositionNotice position, int count) {
        MutableComponent line = Component.literal("[sin30°]").withStyle(ChatFormatting.GRAY)
                .append(Component.literal("ServerTeleport Detected").withStyle(ChatFormatting.GOLD));
        if (count > 1) {
            line.append(Component.literal(" x" + count).withStyle(ChatFormatting.YELLOW));
        }
        if (position.reachEligible()) {
            line.append(Component.literal(" ✓").withStyle(ChatFormatting.GREEN));
        }
        return line;
    }

    private static void queuePositionNotice(ClientPacketListener listener, PositionNotice position) {
        if (listener == pendingListener && pendingPosition != null
                && position.samePositionPayload(pendingPosition)) {
            pendingPositionCount++;
            pendingPosition = position.mergeEligibility(pendingPosition);
            return;
        }
        flushPositionNotice();
        pendingPosition = position;
        pendingListener = listener;
        pendingPositionCount = 1;
    }

}
