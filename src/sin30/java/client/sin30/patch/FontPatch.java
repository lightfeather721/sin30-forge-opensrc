package client.sin30.patch;

import asm.patchify.annotation.Patch;
import asm.patchify.annotation.Transform;
import client.sin30.modules.impl.ghost.NameProtect;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

@Patch(Font.class)
public final class FontPatch {
    static void protectArgument(MethodNode method, Class<?> textType) {
        InsnList code = new InsnList();
        code.add(new VarInsnNode(Opcodes.ALOAD, 1));
        String descriptor = Type.getDescriptor(textType);
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, Type.getInternalName(NameProtect.class),
                "protect", "(" + descriptor + ")" + descriptor, false));
        code.add(new VarInsnNode(Opcodes.ASTORE, 1));
        method.instructions.insert(code);
    }
    @Transform(method = "drawInternal", desc = "(Ljava/lang/String;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;IIZ)I")
    public static void drawString(MethodNode method) { protectArgument(method, String.class); }
    @Transform(method = "drawInternal", desc = "(Lnet/minecraft/util/FormattedCharSequence;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)I")
    public static void drawSequence(MethodNode method) { protectArgument(method, FormattedCharSequence.class); }
    @Transform(method = "drawInBatch8xOutline", desc = "(Lnet/minecraft/util/FormattedCharSequence;FFIILorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;I)V")
    public static void drawOutline(MethodNode method) { protectArgument(method, FormattedCharSequence.class); }
    @Transform(method = "width", desc = "(Ljava/lang/String;)I")
    public static void widthString(MethodNode method) { protectArgument(method, String.class); }
    @Transform(method = "width", desc = "(Lnet/minecraft/util/FormattedCharSequence;)I")
    public static void widthSequence(MethodNode method) { protectArgument(method, FormattedCharSequence.class); }
    @Transform(method = "width", desc = "(Lnet/minecraft/network/chat/FormattedText;)I")
    public static void widthFormatted(MethodNode method) { protectArgument(method, FormattedText.class); }
}
