package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.server.RunningOnDifferentThreadException;
import net.minecraft.util.thread.BlockableEventLoop;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import client.sin30.Sin30Client;
import client.sin30.network.NativeProtocolCompatibility;
import client.sin30.network.PacketHandlerUtil;

@Patch(PacketUtils.class)
public class PacketUtilsPatch {
    private static final Logger LOGGER = LoggerFactory.getLogger(PacketUtils.class);

    @Inject(
            method = "ensureRunningOnSameThread",
            desc = "(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V",
            at = @At(At.Type.HEAD)
    )
    public static <T extends PacketListener> void onEnsureRunningOnSameThread(Packet<T> packet, T listener, BlockableEventLoop<?> loop, CallbackInfo callbackInfo) throws RunningOnDifferentThreadException {
        if (NativeProtocolCompatibility.isProtectedPacket(packet)) {
            return;
        }
        // Vanilla continues directly to packet.handle(listener) when the
        // caller is already on the target event-loop thread.  Only replace
        // the off-thread path; intercepting both paths causes double handling.
        if (Sin30Client.isReady() && !loop.isSameThread()) {
            callbackInfo.cancel();
            PacketHandlerUtil.processPacket(LOGGER, packet, listener, loop);
        }
    }
}
