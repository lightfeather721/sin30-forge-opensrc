package client.sin30.patch;

import asm.patchify.annotation.Patch;
import asm.patchify.annotation.Transform;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import client.sin30.ClientBase;
import client.sin30.Sin30Client;
import client.sin30.event.impl.PacketEvent;
import client.sin30.event.impl.PrePacketEvent;
import client.sin30.network.NativeProtocolCompatibility;
import client.sin30.network.MatchmakingProbe;
import client.sin30.utils.misc.PacketUtil;
import client.sin30.modules.impl.world.GrimDisabler;
import client.sin30.modules.impl.player.NoFall;

@Patch(Connection.class)
public class ConnectionPatch extends ClientBase {
    /** Slot most recently known by the server for this connection. */
    private static volatile int serverSelectedSlot = -1;
    private static volatile Integer vanillaCorrectionId;
    private static volatile boolean vanillaCorrectionConfirmed;
    private static final ThreadLocal<Boolean> synchronizingSelectedSlot =
            ThreadLocal.withInitial(() -> false);

    public static void clearConnectionState() {
        serverSelectedSlot = -1;
        vanillaCorrectionId = null;
        vanillaCorrectionConfirmed = false;
    }

    public static boolean onPacketReceive(Packet<?> packet) {
        if (packet instanceof ClientboundLoginPacket) {
            serverSelectedSlot = -1;
            vanillaCorrectionId = null;
            vanillaCorrectionConfirmed = false;
        }
        if (packet instanceof ClientboundSetCarriedItemPacket carried) {
            serverSelectedSlot = carried.getSlot();
        }
        MatchmakingProbe.observeIncoming(packet);
        if (mc == null || mc.level == null || mc.player == null || packet == null || !Sin30Client.isReady()) {
            return false;
        }
        // HeyPixel's launcher payloads are protected from generic listeners,
        // but the protocol module must see the challenge before that filter.
        if (NativeProtocolCompatibility.isProtectedPacket(packet)) {
            return false;
        }
        // PositionLook must be observed on the client event-loop thread. The
        // vanilla PacketUtils path below dispatches it after scheduling, so
        // do not run module listeners from Netty's receive thread here.
        if (packet instanceof ClientboundPlayerPositionPacket) {
            return false;
        }
        PrePacketEvent prePacket = new PrePacketEvent(packet);
        Sin30Client.getInstance().getEventBus().call(prePacket);
        if (prePacket.isCancelled()) {
            return true;
        }
        PacketEvent event = new PacketEvent(prePacket.getPacket(), false);
        Sin30Client.getInstance().getEventBus().call(event);
        return event.isCancelled();
    }

    public static boolean onPacketSend(Packet<?> packet) {
        MatchmakingProbe.observeOutgoing(packet);
        // Released Position replies must bypass both owners and consume their
        // marker before the vanilla ACK fast path returns.
        if (consumeQueuedPositionReply(packet)) return false;
        if (mc == null || mc.level == null || mc.player == null || packet == null || !Sin30Client.isReady()) {
            return false;
        }
        if (NativeProtocolCompatibility.isProtectedPacket(packet)) {
            return false;
        }
        if (synchronizingSelectedSlot.get()) {
            return false;
        }
        if (GrimDisabler.shouldCancelOutgoing(packet)) {
            markCorrectionConfirmation(packet);
            return true;
        }
        boolean noFallOwnsCorrection = NoFall.ownsPositionCorrection();
        if (packet instanceof ServerboundAcceptTeleportationPacket) {
            boolean correctionReply = markCorrectionConfirmation(packet);
            if (correctionReply && !noFallOwnsCorrection) return false;
        }
        if (consumeCorrectionMovement(packet)) {
            if (!noFallOwnsCorrection) return false;
        }
        if (mc.hasSingleplayerServer() && isVanillaInteraction(packet)) {
            // The integrated server still traverses Connection.sendPacket.
            // Keep vanilla slot/use ordering untouched in singleplayer.
            if (packet instanceof ServerboundSetCarriedItemPacket carried) {
                serverSelectedSlot = carried.getSlot();
            }
            return false;
        }
        if (PacketUtil.shouldBypass((Packet) packet)) {
            return false;
        }
        PacketEvent event = new PacketEvent(packet, true);
        Sin30Client.getInstance().getEventBus().call(event);
        if (event.isCancelled()) return true;
        Packet<?> finalPacket = event.getPacket();
        if (finalPacket instanceof ServerboundSetCarriedItemPacket carried) {
            serverSelectedSlot = carried.getSlot();
        } else if (finalPacket instanceof ServerboundUseItemPacket use) {
            if (use.getHand() == InteractionHand.MAIN_HAND) synchronizeSelectedSlot();
        } else if (finalPacket instanceof ServerboundUseItemOnPacket useOn
                && useOn.getHand() == InteractionHand.MAIN_HAND) {
            synchronizeSelectedSlot();
        }
        return false;
    }

    static boolean consumeQueuedPositionReply(Packet<?> packet) {
        return (packet instanceof ServerboundAcceptTeleportationPacket
                || packet instanceof ServerboundMovePlayerPacket.PosRot)
                && PacketUtil.queuedPackets.remove(packet);
    }

    /** Called from Position HEAD on the client thread, not the Netty receive queue. */
    public static void beginPositionCorrection(ClientboundPlayerPositionPacket packet) {
        if (packet == null) return;
        vanillaCorrectionId = packet.getId();
        vanillaCorrectionConfirmed = false;
    }

    private static boolean markCorrectionConfirmation(Packet<?> packet) {
        if (!(packet instanceof ServerboundAcceptTeleportationPacket confirmation)
                || !Integer.valueOf(confirmation.getId()).equals(vanillaCorrectionId)) return false;
        vanillaCorrectionConfirmed = true;
        return true;
    }

    private static boolean consumeCorrectionMovement(Packet<?> packet) {
        if (!vanillaCorrectionConfirmed || !(packet instanceof ServerboundMovePlayerPacket)) return false;
        vanillaCorrectionId = null;
        vanillaCorrectionConfirmed = false;
        return true;
    }

    private static boolean isVanillaInteraction(Packet<?> packet) {
        return packet instanceof ServerboundSetCarriedItemPacket
                || packet instanceof ServerboundUseItemPacket
                || packet instanceof ServerboundUseItemOnPacket;
    }

    public static boolean useVanillaPositionPipeline(Packet<?> packet) {
        return packet instanceof ClientboundPlayerPositionPacket && !isRaytraceEnabled();
    }

    private static boolean isRaytraceEnabled() {
        return GrimDisabler.INSTANCE != null && GrimDisabler.INSTANCE.isEnabled();
    }

    private static void synchronizeSelectedSlot() {
        if (mc == null || mc.player == null || mc.getConnection() == null) return;
        int selected = mc.player.getInventory().selected;
        if (selected < 0 || selected > 8 || selected == serverSelectedSlot) return;

        boolean previous = synchronizingSelectedSlot.get();
        synchronizingSelectedSlot.set(true);
        try {
            // Put the slot update immediately before the interaction packet.
            // The re-entry guard keeps listeners from cancelling or reordering
            // this required vanilla state update.
            mc.getConnection().send(new ServerboundSetCarriedItemPacket(selected));
            serverSelectedSlot = selected;
        } finally {
            synchronizingSelectedSlot.set(previous);
        }
    }

    @Transform(method = "channelRead0", desc = "(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V")
    public static void transformReceive(MethodNode methodNode) {
        InsnList header = new InsnList();
        header.add(new VarInsnNode(Opcodes.ALOAD, 2));
        header.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC,
                Type.getInternalName(ConnectionPatch.class),
                "onPacketReceive",
                "(Lnet/minecraft/network/protocol/Packet;)Z",
                false));
        LabelNode label = new LabelNode();
        header.add(new JumpInsnNode(Opcodes.IFEQ, label));
        header.add(new InsnNode(Opcodes.RETURN));
        header.add(label);
        methodNode.instructions.insert(header);
    }

    @Transform(method = "sendPacket", desc = "(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V")
    public static void transformSend(MethodNode methodNode) {
        InsnList header = new InsnList();
        header.add(new VarInsnNode(Opcodes.ALOAD, 1));
        header.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC,
                Type.getInternalName(ConnectionPatch.class),
                "onPacketSend",
                "(Lnet/minecraft/network/protocol/Packet;)Z",
                false));
        LabelNode label = new LabelNode();
        header.add(new JumpInsnNode(Opcodes.IFEQ, label));
        header.add(new InsnNode(Opcodes.RETURN));
        header.add(label);
        methodNode.instructions.insert(header);
    }
}
