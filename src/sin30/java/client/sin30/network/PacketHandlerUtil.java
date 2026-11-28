package client.sin30.network;

import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.server.RunningOnDifferentThreadException;
import net.minecraft.util.thread.BlockableEventLoop;
import org.slf4j.Logger;
import client.sin30.Sin30Client;
import client.sin30.ClientBase;
import client.sin30.event.impl.PacketEvent;
import client.sin30.event.impl.PrePacketEvent;
import client.sin30.event.impl.ReceivePacketEvent;

public class PacketHandlerUtil {
    /** A queued login/respawn would clear its own queue while vanilla changes worlds. */
    public static boolean mustBypassCombatBuffer(Packet<?> packet) {
        if (ClientBase.mc != null && ClientBase.mc.screen instanceof ReceivingLevelScreen) return true;
        if (packet instanceof ClientboundLoginPacket || packet instanceof ClientboundRespawnPacket
                || packet instanceof ClientboundDisconnectPacket) return true;
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> child : bundle.subPackets()) {
                if (mustBypassCombatBuffer(child)) return true;
            }
        }
        return false;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static <T extends PacketListener> void processPacket(Logger logger, Packet<T> packet, T listener, BlockableEventLoop<?> loop) throws RunningOnDifferentThreadException {
        if (loop.isSameThread()) {
            // The vanilla caller handles the packet after this method returns
            // when it is already on the client thread.  Calling handle here
            // would process the same packet twice because PacketUtilsPatch
            // only cancels the off-thread path.
            return;
        }
        loop.executeIfPossible(() -> {
            if (!listener.isAcceptingMessages()) {
                logger.debug("Ignoring packet due to disconnection: {}", packet);
                return;
            }
            try {
                if (!dispatchPositionEvents(packet)) {
                    return;
                }
                ReceivePacketEvent event = new ReceivePacketEvent((Packet<ClientGamePacketListener>) (Packet) packet);
                if (Sin30Client.isReady()) {
                    Sin30Client.instance.getEventBus().call(event);
                    if (event.isCancelled()) {
                        return;
                    }
                }
                packet.handle(listener);
            } catch (Exception exception) {
                if (listener.shouldPropagateHandlingExceptions()) {
                    throw exception;
                }
                logger.error("Failed to handle packet {}, suppressing error", packet, exception);
            }
        });
        throw RunningOnDifferentThreadException.RUNNING_ON_DIFFERENT_THREAD;
    }

    /**
     * PositionLook changes the authoritative client position and must be
     * observed immediately before vanilla handles it, on the same event-loop
     * thread. Running these listeners in Connection.channelRead0 makes the
     * teleport acknowledgement and following movement packets race the
     * correction, which is exactly the state Grim's simulation check sees.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static boolean dispatchPositionEvents(Packet<?> packet) {
        if (!(packet instanceof ClientboundPlayerPositionPacket) || !Sin30Client.isReady()) {
            return true;
        }
        PrePacketEvent prePacket = new PrePacketEvent(packet);
        Sin30Client.instance.getEventBus().call(prePacket);
        if (prePacket.isCancelled()) {
            return false;
        }
        PacketEvent event = new PacketEvent(prePacket.getPacket(), false);
        Sin30Client.instance.getEventBus().call(event);
        return !event.isCancelled();
    }
}
