package client.sin30.patch;

import asm.patchify.annotation.Overwrite;
import asm.patchify.annotation.Patch;
import client.sin30.modules.impl.misc.HwidSpoof;
import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL11;

/** Routes OpenGL renderer/vendor strings through the HWID Spoof module. */
@Patch(GlStateManager.class)
public final class HwidGlStatePatch {
    @Overwrite(method = "_getString", desc = "(I)Ljava/lang/String;")
    public static String getString(int name) {
        String original = GL11.glGetString(name);
        if (name == GL11.GL_RENDERER) return HwidSpoof.renderer(name, original);
        if (name == GL11.GL_VENDOR) return HwidSpoof.vendor(name, original);
        return original;
    }
}
