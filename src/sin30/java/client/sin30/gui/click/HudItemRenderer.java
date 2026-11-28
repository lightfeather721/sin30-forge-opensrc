package client.sin30.gui.click;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

/**
 * Renders ClickGUI item previews through Forge's existing GuiGraphics buffer source.
 *
 * The former implementation redirected every item through a full-screen custom
 * framebuffer and several persistent BufferBuilders. Opening the slot popup could
 * request many item-sheet and foil render types in one frame; that path could grow
 * a native BufferBuilder until Minecraft reported a misleading OutOfMemoryError.
 */
public final class HudItemRenderer {
    private static final float MIN_SIZE = 1.0f;
    private static final float MAX_SIZE = 64.0f;

    private HudItemRenderer() { }

    /** Retained for the world/session cleanup hook; GuiGraphics owns the buffers now. */
    public static void reset() { }

    static void draw(GuiGraphics graphics, ItemStack stack, float x, float y, float size, float opacity) {
        if (graphics == null || stack == null || stack.isEmpty() || opacity <= 0.001f) return;
        if (!Float.isFinite(x) || !Float.isFinite(y)) return;

        float safeSize = Float.isFinite(size)
                ? Math.max(MIN_SIZE, Math.min(MAX_SIZE, size))
                : 16.0f;
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(x, y, 0.0f);
            float scale = safeSize / 16.0f;
            graphics.pose().scale(scale, scale, 1.0f);
            graphics.renderItem(stack, 0, 0);
            graphics.flush();
        } finally {
            graphics.pose().popPose();
        }
    }
}
