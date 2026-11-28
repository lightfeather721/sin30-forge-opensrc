package client.sin30.hud;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import client.sin30.Sin30Client;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** Transparent sin30° standalone mark, loaded directly from the injected JAR. */
public final class IconWatermarkRenderer {
    public static final int SIZE = 32;
    public static final String RESOURCE = "/assets/sin30/branding/sin30-icon.png";
    private static ResourceLocation texture;
    private static boolean failed;
    private IconWatermarkRenderer() { }
    public static void render(GuiGraphics graphics, float x, float y, float scale) {
        if (failed) return;
        RenderSystem.assertOnRenderThread();
        try {
            if (texture == null) {
                try (var stream = client.sin30.utils.misc.Assets.open(RESOURCE)) {
                    if (stream == null) throw new java.io.IOException("Missing " + RESOURCE);
                    var dynamic = new DynamicTexture(NativeImage.read(stream));
                    dynamic.setFilter(true, false);
                    texture = Minecraft.getInstance().getTextureManager().register("sin30_icon_watermark", dynamic);
                }
            }
            graphics.flush();
            graphics.pose().pushPose();
            try {
                graphics.pose().translate(x, y, 0);
                graphics.pose().scale(scale, scale, 1);
                RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
                graphics.setColor(1, 1, 1, 1);
                graphics.blit(texture, 0, 0, 0, 0, SIZE, SIZE, SIZE, SIZE);
                graphics.flush();
            } finally {
                graphics.pose().popPose();
                RenderSystem.disableBlend();
            }
        } catch (Exception error) {
            failed = true;
            Sin30Client.logger.error("Failed to render icon watermark", error);
        }
    }
}
