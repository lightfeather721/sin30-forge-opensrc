package client.sin30.patch;

import asm.patchify.annotation.Overwrite;
import asm.patchify.annotation.Patch;
import client.sin30.modules.impl.misc.HwidSpoof;
import com.mojang.blaze3d.platform.GLX;

/** Routes the F3 CPU line through the HWID Spoof module. */
@Patch(GLX.class)
public final class HwidGlxPatch {
    @Overwrite(method = "_getCpuInfo", desc = "()Ljava/lang/String;")
    public static String getCpuInfo() {
        return HwidSpoof.cpuInfo();
    }
}
