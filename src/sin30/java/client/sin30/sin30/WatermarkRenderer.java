package client.sin30.sin30;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class WatermarkRenderer {
    private static final Logger LOGGER = LogManager.getLogger("Sin30");
    private static ResourceLocation texture;
    private static int width;
    private static int height;
    private static boolean failed;
    private static BufferedImage raster;

    private WatermarkRenderer() {
    }

    public static int guiWidth() { return image().getWidth() / WatermarkImage.SCALE; }
    public static int guiHeight() { return image().getHeight() / WatermarkImage.SCALE; }
    private static BufferedImage image() {
        if (raster == null) {
            try { raster = WatermarkImage.rasterize(WatermarkImage.loadFont()); }
            catch (Exception error) { throw new IllegalStateException("Watermark font", error); }
        }
        return raster;
    }

    public static void render(GuiGraphics graphics, float x, float y, float scale) {
        if (failed) return;
        RenderSystem.assertOnRenderThread();
        try {
            if (texture == null) initialize();
            graphics.flush();
            graphics.pose().pushPose();
            try {
                graphics.pose().translate(x, y, 0);
                graphics.pose().scale(scale / WatermarkImage.SCALE, scale / WatermarkImage.SCALE, 1.0f);
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                graphics.setColor(1, 1, 1, 1);
                graphics.blit(texture, 0, 0, 0.0f, 0.0f, width, height, width, height);
                graphics.flush();
            } finally {
                graphics.pose().popPose();
                RenderSystem.disableBlend();
            }
        } catch (Throwable error) {
            failed = true;
            LOGGER.error("Sin30 HUD rendering failed", error);
        }
    }

    private static void initialize() throws Exception {
        BufferedImage image = image();
        width = image.getWidth();
        height = image.getHeight();
        NativeImage pixels = NativeImage.read(new ByteArrayInputStream(WatermarkImage.png(image)));
        DynamicTexture dynamicTexture = new DynamicTexture(pixels);
        dynamicTexture.setFilter(true, false);
        texture = Minecraft.getInstance().getTextureManager().register("sin30_watermark", dynamicTexture);
        LOGGER.info("Sin30 HUD ready: text={}, font=Google Sans, base size={} GUI px; layout managed by hud",
                WatermarkImage.TEXT, WatermarkImage.FONT_SIZE);
    }
}
