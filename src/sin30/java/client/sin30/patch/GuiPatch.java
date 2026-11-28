package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import client.sin30.Sin30Client;
import client.sin30.modules.impl.render.ScoreBoard;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.scores.Objective;

@Patch(Gui.class)
public final class GuiPatch {
    @Inject(method = "displayScoreboardSidebar", desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/scores/Objective;)V", at = @At(At.Type.HEAD))
    public static void onSidebar(Gui gui, GuiGraphics graphics, Objective objective, CallbackInfo callback) {
        if (Sin30Client.isReady() && ScoreBoard.shouldHideVanilla()) callback.cancel();
    }
}
