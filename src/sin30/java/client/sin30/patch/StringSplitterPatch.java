package client.sin30.patch;

import asm.patchify.annotation.Patch;
import asm.patchify.annotation.Transform;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.FormattedText;
import org.objectweb.asm.tree.MethodNode;

@Patch(StringSplitter.class)
public final class StringSplitterPatch {
    @Transform(method = "splitLines", desc = "(Lnet/minecraft/network/chat/FormattedText;ILnet/minecraft/network/chat/Style;Ljava/util/function/BiConsumer;)V")
    public static void splitLines(MethodNode method) { FontPatch.protectArgument(method, FormattedText.class); }
}
