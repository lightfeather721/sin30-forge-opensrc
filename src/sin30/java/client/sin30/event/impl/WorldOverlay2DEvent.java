package client.sin30.event.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import client.sin30.event.EventMarker;





public record WorldOverlay2DEvent(PoseStack poseStack, GuiGraphics guiGraphics, float partialTick)
        implements EventMarker {
}
