package client.sin30.patch;

import asm.patchify.annotation.Patch;
import asm.patchify.annotation.Transform;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelPipeline;
import net.minecraftforge.network.filters.NetworkFilters;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** Proxy transfers reuse the channel and must retain its existing Forge filters. */
@Patch(NetworkFilters.class)
public final class NetworkFiltersPatch {
    @Transform(method = "lambda$injectIfNecessary$1",
            desc = "(Lnet/minecraft/network/Connection;Lio/netty/channel/ChannelPipeline;Ljava/lang/String;Ljava/util/function/Function;)V")
    public static void transformFilterInstallation(MethodNode method) {
        int sites = 0;
        for (var instruction : method.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode call
                    && call.owner.equals("io/netty/channel/ChannelPipeline") && call.name.equals("addBefore")
                    && call.desc.equals("(Ljava/lang/String;Ljava/lang/String;Lio/netty/channel/ChannelHandler;)Lio/netty/channel/ChannelPipeline;")) {
                method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC,
                        Type.getInternalName(NetworkFiltersPatch.class), "addFilterOnce",
                        "(Lio/netty/channel/ChannelPipeline;Ljava/lang/String;Ljava/lang/String;Lio/netty/channel/ChannelHandler;)Lio/netty/channel/ChannelPipeline;", false));
                sites++;
            }
        }
        if (sites != 1) throw new IllegalStateException("Expected one Forge filter installation site, got " + sites);
    }

    public static ChannelPipeline addFilterOnce(ChannelPipeline pipeline, String before, String name, ChannelHandler filter) {
        synchronized (pipeline) {
            if (pipeline.get(name) == null) pipeline.addBefore(before, name, filter);
        }
        return pipeline;
    }
}
