package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import client.sin30.gui.panel.PanelClickGui;
import net.minecraft.client.renderer.ShaderInstance;

/** Shader JSON blend modes are applied after the GUI's own render setup. */
@Patch(ShaderInstance.class)
public final class ShaderInstancePatch {
    @Inject(method = "apply", desc = "()V", at = @At(At.Type.TAIL))
    public static void onApply(ShaderInstance shader, CallbackInfo ci) {
        PanelClickGui.afterShaderApply();
    }
}
