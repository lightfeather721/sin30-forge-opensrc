package client.sin30.utils.render;

import com.google.common.base.Supplier;
import com.google.common.base.Suppliers;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.image.BufferedImage;
import java.awt.image.RenderedImage;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Stack;
import javax.imageio.ImageIO;
import lombok.Generated;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import client.sin30.ClientBase;
import client.sin30.render.GaussianBlur;
import client.sin30.render.DrawContext;
import client.sin30.render.Path;
import client.sin30.render.ResourceLocationWrapper;
import client.sin30.render.HudGlowRenderer;
import client.sin30.render.shader.ShaderFormats;
import client.sin30.render.shader.ShaderProgram;
import client.sin30.utils.animation.Timer;
import client.sin30.utils.game.EntityUtil;
import client.sin30.utils.render.ColorUtil;
import client.sin30.utils.render.RenderHelper;
import client.sin30.utils.render.RenderUtil.ShadowTexture;

public final class RenderUtil
extends ClientBase {

    public static class ShadowTexture {
        public client.sin30.render.ResourceLocationWrapper resourceLocation =
                new client.sin30.render.ResourceLocationWrapper("texture/remote/"
                        + org.apache.commons.lang3.RandomStringUtils.randomAlphanumeric(16));

        public ShadowTexture(java.awt.image.BufferedImage image) {
            RenderUtil.registerTexture(this.resourceLocation, image);
        }

        public void bind() {
            com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, this.resourceLocation.get());
        }
    }

    private static final Stack<int[]> scissorStack = new Stack<>();
    private static final Map<Integer, RenderUtil.ShadowTexture> shadowCache = new HashMap<>();
    private static ShaderProgram blurShader;
    private static ShaderProgram pathBlurShader;
    private static final Supplier<TextureTarget> textureTargetSupplier;
    private static RenderTarget mainRenderTarget;
    private static ShaderProgram roundedRectShader;
    private static boolean blurFailed;
    private static boolean blurFramePrepared;
    private static boolean blurSourceReady;
    private static long blurCaptureFrameId = Long.MIN_VALUE;
    private static float zLevel;

    public static void drawGradientV(PoseStack poseStack, float x, float y, float width, float height, int colorTop, int colorBottom) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderHelper.resetShaderColor();
        Matrix4f matrix4f = poseStack.last().pose();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder bufferBuilder = Tesselator.getInstance().getBuilder();
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        bufferBuilder.vertex(matrix4f, x, y, zLevel).color(colorTop).endVertex();
        bufferBuilder.vertex(matrix4f, x, y + height, zLevel).color(colorBottom).endVertex();
        bufferBuilder.vertex(matrix4f, x + width, y + height, zLevel).color(colorBottom).endVertex();
        bufferBuilder.vertex(matrix4f, x + width, y, zLevel).color(colorTop).endVertex();
        BufferUploader.drawWithShader(bufferBuilder.end());
        RenderSystem.disableBlend();
    }

    public static void drawGradientH(PoseStack poseStack, float x, float y, float width, float height, int colorLeft, int colorRight) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderHelper.resetShaderColor();
        Matrix4f matrix4f = poseStack.last().pose();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder bufferBuilder = Tesselator.getInstance().getBuilder();
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        bufferBuilder.vertex(matrix4f, x, y, zLevel).color(colorLeft).endVertex();
        bufferBuilder.vertex(matrix4f, x, y + height, zLevel).color(colorLeft).endVertex();
        bufferBuilder.vertex(matrix4f, x + width, y + height, zLevel).color(colorRight).endVertex();
        bufferBuilder.vertex(matrix4f, x + width, y, zLevel).color(colorRight).endVertex();
        BufferUploader.drawWithShader(bufferBuilder.end());
        RenderSystem.disableBlend();
    }

    public static void drawDiamond(PoseStack poseStack, float centerX, float centerY, float size, float widthRatio, float bottomRatio, int color) {
        GL11.glEnable(3042);
        GL11.glBlendFunc(770, 771);
        GL11.glDisable(2929);
        GL11.glDepthMask(false);
        GL11.glEnable(2848);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Matrix4f matrix4f = poseStack.last().pose();
        float alpha = (float)(color >> 24 & 0xFF) / 255.0f;
        float red = (float)(color >> 16 & 0xFF) / 255.0f;
        float green = (float)(color >> 8 & 0xFF) / 255.0f;
        float blue = (float)(color & 0xFF) / 255.0f;
        BufferBuilder bufferBuilder = Tesselator.getInstance().getBuilder();
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        bufferBuilder.vertex(matrix4f, centerX, centerY, 0.0f).color(red, green, blue, alpha).endVertex();
        bufferBuilder.vertex(matrix4f, centerX - size / widthRatio, centerY + size, 0.0f).color(red, green, blue, alpha).endVertex();
        bufferBuilder.vertex(matrix4f, centerX, centerY + size / bottomRatio, 0.0f).color(red, green, blue, alpha).endVertex();
        bufferBuilder.vertex(matrix4f, centerX + size / widthRatio, centerY + size, 0.0f).color(red, green, blue, alpha).endVertex();
        bufferBuilder.vertex(matrix4f, centerX, centerY, 0.0f).color(red, green, blue, alpha).endVertex();
        Tesselator.getInstance().end();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        GL11.glDisable(3042);
        GL11.glEnable(2929);
        GL11.glDepthMask(true);
        GL11.glDisable(2848);
    }

    public static void drawRoundedRect(PoseStack poseStack, float x, float y, float width, float height, float radius, int color) {
        RenderUtil.drawRoundedRect(poseStack, x, y, width, height, radius, 1.0f, color);
    }

    public static void drawRoundedRect(PoseStack poseStack, float x, float y, float width, float height, float radius, float smoothness, int color) {
        if (roundedRectShader == null) {
            roundedRectShader = new ShaderProgram("rounded_rect", "vertex_color", ShaderFormats.POSITION_UV_COLOR);
        }
        if (!roundedRectShader.isValid()) {
            // Rounded-rect shader unavailable on this driver — draw a plain rect instead of crashing.
            RenderUtil.drawFilledRect(poseStack, x, y, width, height, color);
            return;
        }
        Matrix4f matrix4f = poseStack.last().pose();
        roundedRectShader.use();
        GL20.glUniform2f(roundedRectShader.getUniformLocation("Size"), width, height);
        GL20.glUniform1f(roundedRectShader.getUniformLocation("Radius"), radius);
        GL20.glUniform1f(roundedRectShader.getUniformLocation("Smoothness"), smoothness);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder bufferBuilder = tesselator.getBuilder();
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        bufferBuilder.vertex(matrix4f, x, y, 0.0f).uv(0.0f, 0.0f).color(color).endVertex();
        bufferBuilder.vertex(matrix4f, x, y + height, 0.0f).uv(0.0f, 1.0f).color(color).endVertex();
        bufferBuilder.vertex(matrix4f, x + width, y + height, 0.0f).uv(1.0f, 1.0f).color(color).endVertex();
        bufferBuilder.vertex(matrix4f, x + width, y, 0.0f).uv(1.0f, 0.0f).color(color).endVertex();
        BufferUploader.draw(bufferBuilder.end());
        RenderSystem.disableBlend();
        roundedRectShader.stopUsing();
    }

    public static void drawRoundedRectCorners(PoseStack poseStack, float x, float y, float width, float height, float radius, boolean topLeft, boolean topRight, boolean bottomLeft, boolean bottomRight, int color) {
        if (radius <= 0.0f || !topLeft && !topRight && !bottomLeft && !bottomRight) {
            RenderUtil.drawFilledRect(poseStack, x, y, width, height, color);
            return;
        }
        radius = Math.min(radius, Math.min(width, height) / 2.0f);
        float innerWidth = width - 2.0f * radius;
        float innerHeight = height - 2.0f * radius;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (innerWidth > 0.0f && innerHeight > 0.0f) {
            RenderUtil.drawFilledRect(poseStack, x + radius, y + radius, innerWidth, innerHeight, color);
        }
        if (innerWidth > 0.0f) {
            RenderUtil.drawFilledRect(poseStack, x + radius, y, innerWidth, radius, color);
            RenderUtil.drawFilledRect(poseStack, x + radius, y + height - radius, innerWidth, radius, color);
        }
        if (innerHeight > 0.0f) {
            RenderUtil.drawFilledRect(poseStack, x, y + radius, radius, innerHeight, color);
            RenderUtil.drawFilledRect(poseStack, x + width - radius, y + radius, radius, innerHeight, color);
        }
        if (topLeft) {
            RenderUtil.pushScissor((int)x, (int)y, (int)radius, (int)radius);
            RenderUtil.drawRoundedRect(poseStack, x, y, radius * 2.0f, radius * 2.0f, radius, color);
            RenderUtil.popScissor();
        } else {
            RenderUtil.drawFilledRect(poseStack, x, y, radius, radius, color);
        }
        if (topRight) {
            RenderUtil.pushScissor((int)(x + width - radius), (int)y, (int)radius, (int)radius);
            RenderUtil.drawRoundedRect(poseStack, x + width - radius * 2.0f, y, radius * 2.0f, radius * 2.0f, radius, color);
            RenderUtil.popScissor();
        } else {
            RenderUtil.drawFilledRect(poseStack, x + width - radius, y, radius, radius, color);
        }
        if (bottomLeft) {
            RenderUtil.pushScissor((int)x, (int)(y + height - radius), (int)radius, (int)radius);
            RenderUtil.drawRoundedRect(poseStack, x, y + height - radius * 2.0f, radius * 2.0f, radius * 2.0f, radius, color);
            RenderUtil.popScissor();
        } else {
            RenderUtil.drawFilledRect(poseStack, x, y + height - radius, radius, radius, color);
        }
        if (bottomRight) {
            RenderUtil.pushScissor((int)(x + width - radius), (int)(y + height - radius), (int)radius, (int)radius);
            RenderUtil.drawRoundedRect(poseStack, x + width - radius * 2.0f, y + height - radius * 2.0f, radius * 2.0f, radius * 2.0f, radius, color);
            RenderUtil.popScissor();
        } else {
            RenderUtil.drawFilledRect(poseStack, x + width - radius, y + height - radius, radius, radius, color);
        }
        RenderSystem.enableBlend();
    }

    public static void beginBlurFrame() {
        beginBlurFrame(System.nanoTime());
    }

    /**
     * The world-overlay and HUD hooks run in the same GameRenderer frame.  Both
     * used to blit the full framebuffer independently, which introduced a large
     * GPU synchronization point twice per frame.  Reuse one immutable world
     * snapshot for every blur card in that frame instead.
     */
    public static void beginBlurFrame(long frameId) {
        if (blurFailed) {
            return;
        }
        try {
            if (blurCaptureFrameId != frameId) {
                blurCaptureFrameId = frameId;
                blurSourceReady = false;
            }
            blurFramePrepared = true;
        } catch (Exception exception) {
            logger.error("Error while preparing HUD blur", exception);
            blurFailed = true;
            blurFramePrepared = false;
        }
    }

    public static void endBlurFrame() {
        blurFramePrepared = false;
    }

    /** Clears frame-local blur state after a profile reset or a new render session. */
    public static void resetFrameState() {
        blurFramePrepared = false;
        blurSourceReady = false;
        blurCaptureFrameId = Long.MIN_VALUE;
    }

    private static TextureTarget getBlurSource() {
        // Defer the full framebuffer copy until a visible component actually
        // requests blur.  Injection with all blur HUDs hidden now costs no
        // framebuffer copy at all.
        if (!blurSourceReady) {
            RenderUtil.captureBlurSource();
            blurSourceReady = true;
        }
        return textureTargetSupplier.get();
    }

    private static void captureBlurSource() {
        if (mainRenderTarget == null) {
            mainRenderTarget = mc.getMainRenderTarget();
        }
        TextureTarget textureTarget = textureTargetSupplier.get();
        if (textureTarget.width != mainRenderTarget.width || textureTarget.height != mainRenderTarget.height) {
            textureTarget.resize(mainRenderTarget.width, mainRenderTarget.height, Minecraft.ON_OSX);
        }
        textureTarget.bindWrite(false);
        RenderHelper.blitRenderTarget(mainRenderTarget, new PoseStack(), textureTarget.width, textureTarget.height);
        mainRenderTarget.bindWrite(false);
    }

    public static void drawBlurredRect(PoseStack poseStack, float x, float y, float width, float height, float radius, float blurRadius, float opacity, int color) {
        HudGlowRenderer.captureRoundedSurface(poseStack, x, y, width, height, radius, opacity);
        try {
            if (blurFailed) {
                return;
            }
            if (blurShader == null) {
                blurShader = new ShaderProgram("blur", ShaderFormats.POSITION_UV_COLOR);
            }
            if (!blurShader.isValid()) {
                // Blur shader unavailable on this driver — disable blur for the rest of the session.
                blurFailed = true;
                return;
            }
            TextureTarget textureTarget = RenderUtil.getBlurSource();
            Matrix4f matrix4f = poseStack.last().pose();
            int blendColor = color == 0 ? ColorUtil.fromARGB(255, 255, 255, 255) : color;
            blendColor = ColorUtil.withAlpha(blendColor, opacity);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            blurShader.use();
            GL20.glUniform1i(blurShader.getUniformLocation("Sampler0"), 0);
            GlStateManager._activeTexture(33984);
            GlStateManager._bindTexture(textureTarget.getColorTextureId());
            GL20.glUniform2f(blurShader.getUniformLocation("Size"), width, height);
            GL20.glUniform4f(blurShader.getUniformLocation("Radius"), radius, radius, radius, radius);
            GL20.glUniform1f(blurShader.getUniformLocation("Smoothness"), 1.0f);
            GL20.glUniform1f(blurShader.getUniformLocation("BlurRadius"), blurRadius);
            GL20.glUniform1f(blurShader.getUniformLocation("Opacity"), opacity);
            Tesselator tesselator = Tesselator.getInstance();
            BufferBuilder bufferBuilder = tesselator.getBuilder();
            bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            bufferBuilder.vertex(matrix4f, x, y, 0.0f).uv(0.0f, 1.0f).color(blendColor).endVertex();
            bufferBuilder.vertex(matrix4f, x, y + height, 0.0f).uv(0.0f, 0.0f).color(blendColor).endVertex();
            bufferBuilder.vertex(matrix4f, x + width, y + height, 0.0f).uv(1.0f, 0.0f).color(blendColor).endVertex();
            bufferBuilder.vertex(matrix4f, x + width, y, 0.0f).uv(1.0f, 1.0f).color(blendColor).endVertex();
            BufferUploader.draw(bufferBuilder.end());
            GlStateManager._bindTexture(0);
            blurShader.stopUsing();
            RenderSystem.disableBlend();
        } catch (Exception exception) {
            logger.error("Error while rendering blur", exception);
            blurFailed = true;
        }
    }

    public static void drawBlurredPath(PoseStack poseStack, DrawContext drawContext, Path path, float blurRadius, float opacity) {
        try {
            if (blurFailed || path == null || drawContext == null || opacity <= 0.001f) {
                return;
            }
            if (pathBlurShader == null) {
                pathBlurShader = new ShaderProgram("path_blur", ShaderFormats.POSITION_UV_COLOR);
            }
            if (!pathBlurShader.isValid()) {
                blurFailed = true;
                return;
            }
            TextureTarget textureTarget = RenderUtil.getBlurSource();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            pathBlurShader.use();
            GL20.glUniform1i(pathBlurShader.getUniformLocation("Sampler0"), 0);
            GlStateManager._activeTexture(33984);
            GlStateManager._bindTexture(textureTarget.getColorTextureId());
            GL20.glUniform1f(pathBlurShader.getUniformLocation("BlurRadius"), blurRadius);
            GL20.glUniform1f(pathBlurShader.getUniformLocation("Opacity"), opacity);
            drawContext.drawPathWithActiveShader(path, -1);
            GlStateManager._bindTexture(0);
            pathBlurShader.stopUsing();
            RenderSystem.disableBlend();
        } catch (Exception exception) {
            logger.error("Error while rendering path blur", exception);
            blurFailed = true;
        }
    }

    public static void pushScissor(int x, int y, int width, int height) {
        int guiScale = (int)mc.getWindow().getGuiScale();
        int scaledX = x * guiScale;
        int scaledY = mc.getWindow().getHeight() - (y + height) * guiScale;
        int scaledWidth = width * guiScale;
        int scaledHeight = height * guiScale;
        int[] parentBounds = new int[4];
        if (!scissorStack.isEmpty()) {
            parentBounds = scissorStack.peek();
        } else {
            parentBounds[0] = 0;
            parentBounds[1] = 0;
            parentBounds[2] = mc.getWindow().getWidth();
            parentBounds[3] = mc.getWindow().getHeight();
        }
        int clippedX = Math.max(scaledX, parentBounds[0]);
        int clippedY = Math.max(scaledY, parentBounds[1]);
        int clippedWidth = Math.min(scaledX + scaledWidth, parentBounds[0] + parentBounds[2]) - clippedX;
        int clippedHeight = Math.min(scaledY + scaledHeight, parentBounds[1] + parentBounds[3]) - clippedY;
        int[] clippedBounds = new int[]{clippedX, clippedY, clippedWidth, clippedHeight};
        scissorStack.push(clippedBounds);
        RenderSystem.enableScissor(clippedBounds[0], clippedBounds[1], clippedBounds[2], clippedBounds[3]);
    }

    public static void popScissor() {
        if (scissorStack.isEmpty()) {
            RenderSystem.disableScissor();
            return;
        }
        scissorStack.pop();
        if (scissorStack.isEmpty()) {
            RenderSystem.disableScissor();
        } else {
            int[] bounds = scissorStack.peek();
            RenderSystem.enableScissor(bounds[0], bounds[1], bounds[2], bounds[3]);
        }
    }

    public static void drawTexturedRect(PoseStack poseStack, int x, int y, int width, int height, int u, int v, int regionWidth, int regionHeight, int textureWidth, int textureHeight) {
        float u0 = (float)u / (float)textureWidth;
        float u1 = (float)(u + regionWidth) / (float)textureWidth;
        float v0 = (float)v / (float)textureHeight;
        float v1 = (float)(v + regionHeight) / (float)textureHeight;
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        BufferBuilder bufferBuilder = Tesselator.getInstance().getBuilder();
        Matrix4f matrix4f = poseStack.last().pose();
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        bufferBuilder.vertex(matrix4f, (float)x, (float)(y + height), 0.0f).uv(u0, v1).endVertex();
        bufferBuilder.vertex(matrix4f, (float)(x + width), (float)(y + height), 0.0f).uv(u1, v1).endVertex();
        bufferBuilder.vertex(matrix4f, (float)(x + width), (float)y, 0.0f).uv(u1, v0).endVertex();
        bufferBuilder.vertex(matrix4f, (float)x, (float)y, 0.0f).uv(u0, v0).endVertex();
        BufferUploader.drawWithShader(bufferBuilder.end());
    }

    public static void drawFilledRect(PoseStack poseStack, float x, float y, float width, float height, int color) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderHelper.setShaderColor(color);
        RenderUtil.drawFilledRect(poseStack, x, y, width, height);
        RenderSystem.disableBlend();
        RenderHelper.resetShaderColor();
    }

    public static void drawFilledRect(PoseStack poseStack, float x, float y, float width, float height) {
        Matrix4f matrix4f = poseStack.last().pose();
        RenderSystem.setShader(GameRenderer::getPositionShader);
        BufferBuilder bufferBuilder = Tesselator.getInstance().getBuilder();
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        bufferBuilder.vertex(matrix4f, x, y, zLevel).endVertex();
        bufferBuilder.vertex(matrix4f, x, y + height, zLevel).endVertex();
        bufferBuilder.vertex(matrix4f, x + width, y + height, zLevel).endVertex();
        bufferBuilder.vertex(matrix4f, x + width, y, zLevel).endVertex();
        BufferUploader.drawWithShader(bufferBuilder.end());
    }

    public static void drawSolidBox(AABB aABB, PoseStack poseStack) {
        Matrix4f matrix4f = poseStack.last().pose();
        BufferBuilder bufferBuilder = Tesselator.getInstance().getBuilder();
        RenderSystem.setShader(GameRenderer::getPositionShader);
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.minY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.minY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.minY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.minY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.maxY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.maxY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.maxY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.maxY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.minY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.maxY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.maxY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.minY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.minY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.maxY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.maxY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.minY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.minY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.minY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.maxY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.maxY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.minY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.minY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.maxY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.maxY, (float)aABB.minZ).endVertex();
        BufferUploader.drawWithShader(bufferBuilder.end());
    }

    public static void drawOutlineBox(AABB aABB, PoseStack poseStack) {
        Matrix4f matrix4f = poseStack.last().pose();
        BufferBuilder bufferBuilder = Tesselator.getInstance().getBuilder();
        RenderSystem.setShader(GameRenderer::getPositionShader);
        bufferBuilder.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION);
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.minY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.minY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.minY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.minY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.minY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.minY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.minY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.minY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.minY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.maxY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.minY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.maxY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.minY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.maxY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.minY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.maxY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.maxY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.maxY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.maxY, (float)aABB.minZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.maxY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.maxX, (float)aABB.maxY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.maxY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.maxY, (float)aABB.maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, (float)aABB.minX, (float)aABB.maxY, (float)aABB.minZ).endVertex();
        BufferUploader.drawWithShader(bufferBuilder.end());
    }

    /** Sin30-style soft edge bloom for block ESP boxes. */
    public static void drawGlowOutlineBox(AABB box, PoseStack poseStack,
                                          float red, float green, float blue,
                                          float opacity) {
        drawGlowOutlineBox(box, poseStack, red, green, blue, opacity, 14.0f, 2.0f, 2.0f);
    }

    /**
     * Draws a sin30 box halo while preserving the ChestESP glow controls.
     * Radius changes the halo width, compression tightens the outer passes, and
     * intensity scales their opacity.
     */
    public static void drawGlowOutlineBox(AABB box, PoseStack poseStack,
                                          float red, float green, float blue,
                                          float opacity, float radius,
                                          float compression, float intensity) {
        if (box == null || poseStack == null || opacity <= 0.001f) return;
        opacity = Mth.clamp(opacity, 0.0f, 1.0f);
        radius = Mth.clamp(radius, 1.0f, 30.0f);
        compression = Mth.clamp(compression, 1.0f, 10.0f);
        intensity = Mth.clamp(intensity, 0.1f, 2.0f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        try {
            // Wide, faint passes provide the bloom halo; the final thin pass
            // keeps the actual block edge crisp and readable.
            float halo = Math.max(1.5f, radius * 0.5f);
            float compressionScale = 1.0f / (0.75f + compression * 0.25f);
            float[] widths = {halo, Math.max(1.5f, halo * 0.72f * compressionScale),
                    Math.max(1.5f, halo * 0.44f * compressionScale), 1.5f};
            float intensityScale = intensity / 2.0f;
            float[] alphas = {0.06f * intensityScale, 0.10f * intensityScale,
                    0.17f * intensityScale, 0.42f * intensityScale};
            for (int i = 0; i < widths.length; ++i) {
                RenderSystem.lineWidth(widths[i]);
                RenderSystem.setShaderColor(red, green, blue, alphas[i] * opacity);
                drawOutlineBox(box, poseStack);
            }
        } finally {
            RenderSystem.lineWidth(1.0f);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
        }
    }

    public static boolean isHovered(float x, float y, float width, float height, int mouseX, int mouseY) {
        return (float)mouseX >= x && (float)mouseY >= y && (float)mouseX < x + width && (float)mouseY < y + height;
    }

    public static void drawQuad(BufferBuilder bufferBuilder, Matrix4f matrix4f, float left, float top, float right, float bottom, Color color) {
        float red = (float)color.getRed() / 255.0f;
        float green = (float)color.getGreen() / 255.0f;
        float blue = (float)color.getBlue() / 255.0f;
        float alpha = (float)color.getAlpha() / 255.0f;
        bufferBuilder.vertex(matrix4f, left, bottom, 0.0f).color(red, green, blue, alpha).endVertex();
        bufferBuilder.vertex(matrix4f, right, bottom, 0.0f).color(red, green, blue, alpha).endVertex();
        bufferBuilder.vertex(matrix4f, right, top, 0.0f).color(red, green, blue, alpha).endVertex();
        bufferBuilder.vertex(matrix4f, left, top, 0.0f).color(red, green, blue, alpha).endVertex();
    }

    public static void drawAimRangeCircle(PoseStack poseStack, Entity player, float partialTicks, float radius,
                                          int red, int green, int blue, float thickness) {
        drawAimRangeCircle(poseStack, player, partialTicks, radius, red, green, blue, thickness, 1.0f);
    }

    public static void drawAimRangeCircle(PoseStack poseStack, Entity player, float partialTicks, float radius,
                                          int red, int green, int blue, float thickness, float opacity) {
        if (player == null) {
            return;
        }
        drawAimRangeCircle(poseStack, EntityUtil.getInterpolatedPos(player, partialTicks), radius,
                red, green, blue, thickness, opacity);
    }

    /** Draws a range circle around a fixed world position without requiring a render entity. */
    public static void drawAimRangeCircle(PoseStack poseStack, Vec3 position, float radius,
                                          int red, int green, int blue, float thickness, float opacity) {
        opacity = Mth.clamp(opacity, 0.0f, 1.0f);
        if (position == null || radius <= 0.01f || opacity <= 0.001f) {
            return;
        }
        red = Mth.clamp(red, 0, 255);
        green = Mth.clamp(green, 0, 255);
        blue = Mth.clamp(blue, 0, 255);
        thickness = Mth.clamp(thickness, 0.5f, 6.0f);
        float centerX = (float)position.x();
        float centerY = (float)position.y() + 0.035f;
        float centerZ = (float)position.z();
        Matrix4f matrix = poseStack.last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.depthMask(false);
        // Render after world depth so nearby blocks never occlude the indicator.
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        try {
            float glowHalfWidth = 0.05f + thickness * 0.04f;
            float coreHalfWidth = 0.015f + thickness * 0.01f;
            RenderUtil.drawRangeBand(matrix, centerX, centerY, centerZ,
                    Math.max(0.0f, radius - glowHalfWidth), radius + glowHalfWidth,
                    red, green, blue, Math.round(10.0f * opacity));
            RenderUtil.drawRangeBand(matrix, centerX, centerY + 0.002f, centerZ,
                    Math.max(0.0f, radius - coreHalfWidth), radius + coreHalfWidth,
                    red, green, blue, Math.round(72.0f * opacity));

            BufferBuilder lineBuilder = Tesselator.getInstance().getBuilder();
            lineBuilder.begin(VertexFormat.Mode.LINE_STRIP, DefaultVertexFormat.POSITION_COLOR);
            int segments = 128;
            for (int i = 0; i <= segments; ++i) {
                double angle = (double)i / (double)segments * Math.PI * 2.0;
                float px = centerX + (float)Math.cos(angle) * radius;
                float pz = centerZ + (float)Math.sin(angle) * radius;
                lineBuilder.vertex(matrix, px, centerY + 0.005f, pz)
                        .color(red, green, blue, Math.round(220.0f * opacity)).endVertex();
            }
            RenderSystem.lineWidth(thickness);
            BufferUploader.drawWithShader(lineBuilder.end());
        } finally {
            RenderSystem.lineWidth(1.0f);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    private static void drawRangeBand(Matrix4f matrix, float centerX, float centerY, float centerZ,
                                      float innerRadius, float outerRadius,
                                      int red, int green, int blue, int alpha) {
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        int segments = 128;
        for (int i = 0; i <= segments; ++i) {
            double angle = (double)i / (double)segments * Math.PI * 2.0;
            float cos = (float)Math.cos(angle);
            float sin = (float)Math.sin(angle);
            builder.vertex(matrix, centerX + cos * innerRadius, centerY, centerZ + sin * innerRadius)
                    .color(red, green, blue, 0).endVertex();
            builder.vertex(matrix, centerX + cos * outerRadius, centerY, centerZ + sin * outerRadius)
                    .color(red, green, blue, alpha).endVertex();
        }
        BufferUploader.drawWithShader(builder.end());
    }

    public static void drawOrbitArrowEffect(PoseStack poseStack, Entity entity, float partialTicks) {
        if (entity == null || mc == null || mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
            return;
        }
        Vec3 position = EntityUtil.getInterpolatedPos(entity, partialTicks);
        float entityHeight = Math.max(0.9f, entity.getBbHeight());
        float entityWidth = Math.max(0.45f, entity.getBbWidth());
        long now = System.currentTimeMillis();
        float rotation = (float)((double)(now % 3800L) / 3800.0 * Math.PI * 2.0);
        float pulse = 1.0f + (float)Math.sin((double)now * 0.006) * 0.075f;

        poseStack.pushPose();
        poseStack.translate(position.x(), position.y() + (double)entityHeight * 0.52, position.z());
        poseStack.mulPose(mc.gameRenderer.getMainCamera().rotation());
        Matrix4f matrix = poseStack.last().pose();

        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        try {
            RenderUtil.drawOrbitAura(matrix, Math.max(0.62f, entityWidth * 1.18f), entityHeight * 0.61f);
            float orbitX = Math.max(0.68f, entityWidth * 1.22f);
            float orbitY = Math.max(0.72f, entityHeight * 0.49f);
            RenderUtil.drawOrbitArrowLayer(matrix, rotation, orbitX, orbitY, 1.95f * pulse, 18, false, now);
            RenderUtil.drawOrbitArrowLayer(matrix, rotation, orbitX, orbitY, 1.48f * pulse, 50, false, now);
            RenderUtil.drawOrbitArrowLayer(matrix, rotation, orbitX, orbitY, 1.0f * pulse, 180, true, now);
            RenderUtil.drawOrbitArrowLayer(matrix, rotation, orbitX, orbitY, 0.64f * pulse, 205, true, now);
        } finally {
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            poseStack.popPose();
        }
    }

    private static void drawOrbitAura(Matrix4f matrix, float radiusX, float radiusY) {
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        builder.vertex(matrix, 0.0f, 0.0f, 0.012f).color(70, 225, 245, 27).endVertex();
        int segments = 56;
        for (int i = 0; i <= segments; ++i) {
            double angle = (double)i / (double)segments * Math.PI * 2.0;
            builder.vertex(matrix,
                    (float)Math.cos(angle) * radiusX,
                    (float)Math.sin(angle) * radiusY,
                    0.012f).color(70, 225, 245, 0).endVertex();
        }
        BufferUploader.drawWithShader(builder.end());
    }

    private static void drawOrbitArrowLayer(Matrix4f matrix, float rotation, float orbitX, float orbitY,
                                            float scale, int alpha, boolean brighten, long now) {
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < 4; ++i) {
            float angle = rotation + (float)i * ((float)Math.PI * 0.5f);
            float centerX = (float)Math.cos(angle) * orbitX;
            float centerY = (float)Math.sin(angle) * orbitY;
            float hue = ((float)(now % 7000L) / 7000.0f + (float)i * 0.18f) % 1.0f;
            int rgb = Color.HSBtoRGB(hue, 0.58f, 1.0f);
            int red = rgb >> 16 & 0xFF;
            int green = rgb >> 8 & 0xFF;
            int blue = rgb & 0xFF;
            if (brighten) {
                red = Math.min(255, (red + 255) / 2 + 28);
                green = Math.min(255, (green + 255) / 2 + 28);
                blue = Math.min(255, (blue + 255) / 2 + 28);
            }
            RenderUtil.emitOrbitChevron(builder, matrix, centerX, centerY, angle,
                    0.46f * scale, 0.36f * scale, 0.105f * scale,
                    red, green, blue, alpha);
        }
        BufferUploader.drawWithShader(builder.end());
    }

    private static void emitOrbitChevron(BufferBuilder builder, Matrix4f matrix,
                                         float centerX, float centerY, float angle,
                                         float width, float height, float thickness,
                                         int red, int green, int blue, int alpha) {
        float halfWidth = width * 0.5f;
        float halfHeight = height * 0.5f;
        float[][] leftArm = new float[][]{
                {0.0f, halfHeight},
                {0.0f, halfHeight - thickness * 1.35f},
                {-halfWidth + thickness, -halfHeight},
                {-halfWidth, -halfHeight}
        };
        float[][] rightArm = new float[][]{
                {halfWidth, -halfHeight},
                {halfWidth - thickness, -halfHeight},
                {0.0f, halfHeight - thickness * 1.35f},
                {0.0f, halfHeight}
        };
        RenderUtil.emitOrbitQuad(builder, matrix, leftArm, centerX, centerY, angle, red, green, blue, alpha);
        RenderUtil.emitOrbitQuad(builder, matrix, rightArm, centerX, centerY, angle, red, green, blue, alpha);
    }

    private static void emitOrbitQuad(BufferBuilder builder, Matrix4f matrix, float[][] points,
                                      float centerX, float centerY, float angle,
                                      int red, int green, int blue, int alpha) {
        float radialX = (float)Math.cos(angle);
        float radialY = (float)Math.sin(angle);
        float tangentX = -radialY;
        float tangentY = radialX;
        for (float[] point : points) {
            float x = centerX + tangentX * point[0] + radialX * point[1];
            float y = centerY + tangentY * point[0] + radialY * point[1];
            builder.vertex(matrix, x, y, 0.02f).color(red, green, blue, alpha).endVertex();
        }
    }

    /** Backwards-compatible RGB entry point for callers that do not expose alpha. */
    public static void drawSpiralEffect(PoseStack poseStack, Entity entity, float partialTicks,
                                        int red, int green, int blue, float speed) {
        drawSpiralEffect(poseStack, entity, partialTicks,
                ColorUtil.fromRGB(Mth.clamp(red, 0, 255), Mth.clamp(green, 0, 255), Mth.clamp(blue, 0, 255)), speed);
    }

    /** Draw a spiral using one packed ARGB value from the GlowESP-style color picker. */
    public static void drawSpiralEffect(PoseStack poseStack, Entity entity, float partialTicks,
                                        int argb, float speed) {
        double topY;
        double posZ;
        double posX;
        double offsetX;
        double offsetZ;
        double angle;
        int outerColor;
        if (mc == null || mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
            return;
        }
        Color spiralColor = new Color(argb, true);
        double cycleMs = 2000.0 / Mth.clamp(speed, 0.25f, 4.0f);
        double cycleTime = (double)System.currentTimeMillis() % cycleMs;
        boolean secondHalf = cycleTime > cycleMs / 2.0;
        double progress = cycleTime / (cycleMs / 2.0);
        progress = secondHalf ? (progress -= 1.0) : 1.0 - progress;
        progress = progress < 0.5 ? 2.0 * progress * progress : 1.0 - Math.pow(-2.0 * progress + 2.0, 2.0) / 2.0;
        Vec3 vec3 = EntityUtil.getInterpolatedPos(entity, partialTicks);
        double entityX = vec3.x();
        double entityY = vec3.y();
        double entityZ = vec3.z();
        float entityHeight = entity.getBbHeight();
        double entityWidth = (double)entity.getBbWidth() * 0.975;
        double heightOffset = (double)entityHeight * progress;
        double extraOffset = (double)entityHeight / 1.2 * (progress > 0.5 ? 1.0 - progress : progress) * (double)(secondHalf ? -1 : 1);
        double ringY = entityY + heightOffset;
        double ringTopY = ringY + extraOffset;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        Matrix4f matrix4f = poseStack.last().pose();
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder bufferBuilder = tesselator.getBuilder();
        bufferBuilder.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        int segments = 60;
        for (int i = 0; i <= segments; ++i) {
            int baseColor = spiralColor.getRGB();
            outerColor = ColorUtil.withAlphaColor(spiralColor, 0.004f).getRGB();
            angle = (double)i / (double)segments * Math.PI * 2.0;
            offsetZ = Math.cos(angle) * entityWidth;
            offsetX = Math.sin(angle) * entityWidth;
            posX = entityX + offsetZ;
            posZ = entityZ + offsetX;
            topY = ringY;
            double topY2 = ringTopY;
            bufferBuilder.vertex(matrix4f, (float)posX, (float)topY, (float)posZ).color(baseColor).endVertex();
            bufferBuilder.vertex(matrix4f, (float)posX, (float)topY2, (float)posZ).color(outerColor).endVertex();
        }
        BufferBuilder.RenderedBuffer renderedBuffer = bufferBuilder.end();
        if (renderedBuffer != null) {
            BufferUploader.drawWithShader(renderedBuffer);
        }
        bufferBuilder = Tesselator.getInstance().getBuilder();
        bufferBuilder.begin(VertexFormat.Mode.LINE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        RenderSystem.lineWidth(1.0f);
        for (int i = 0; i <= segments; ++i) {
            outerColor = ColorUtil.withAlphaColor(spiralColor, 0.004f).getRGB();
            angle = (double)i / (double)segments * Math.PI * 2.0;
            offsetZ = Math.cos(angle) * entityWidth;
            offsetX = Math.sin(angle) * entityWidth;
            posX = entityX + offsetZ;
            posZ = entityZ + offsetX;
            topY = ringY;
            bufferBuilder.vertex(matrix4f, (float)posX, (float)topY, (float)posZ).color(outerColor).endVertex();
        }
        BufferUploader.drawWithShader(bufferBuilder.end());
        RenderSystem.lineWidth(1.0f);
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
    }

    public static void drawColoredBox(AABB aABB, PoseStack poseStack, Color topColor, Color bottomColor) {
        Matrix4f matrix4f = poseStack.last().pose();
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder bufferBuilder = tesselator.getBuilder();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.lineWidth(1.5f);
        bufferBuilder.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        float minX = (float)aABB.minX;
        float minY = (float)aABB.minY;
        float minZ = (float)aABB.minZ;
        float maxX = (float)aABB.maxX;
        float maxY = (float)aABB.maxY;
        float maxZ = (float)aABB.maxZ;
        bufferBuilder.vertex(matrix4f, minX, minY, minZ).color(bottomColor.getRed(), bottomColor.getGreen(), bottomColor.getBlue(), bottomColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, minZ).color(bottomColor.getRed(), bottomColor.getGreen(), bottomColor.getBlue(), bottomColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, minZ).color(bottomColor.getRed(), bottomColor.getGreen(), bottomColor.getBlue(), bottomColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, maxZ).color(bottomColor.getRed(), bottomColor.getGreen(), bottomColor.getBlue(), bottomColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, maxZ).color(bottomColor.getRed(), bottomColor.getGreen(), bottomColor.getBlue(), bottomColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, maxZ).color(bottomColor.getRed(), bottomColor.getGreen(), bottomColor.getBlue(), bottomColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, maxZ).color(bottomColor.getRed(), bottomColor.getGreen(), bottomColor.getBlue(), bottomColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, minZ).color(bottomColor.getRed(), bottomColor.getGreen(), bottomColor.getBlue(), bottomColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, minZ).color(topColor.getRed(), topColor.getGreen(), topColor.getBlue(), topColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, minZ).color(topColor.getRed(), topColor.getGreen(), topColor.getBlue(), topColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, minZ).color(topColor.getRed(), topColor.getGreen(), topColor.getBlue(), topColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, maxZ).color(topColor.getRed(), topColor.getGreen(), topColor.getBlue(), topColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, maxZ).color(topColor.getRed(), topColor.getGreen(), topColor.getBlue(), topColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, maxZ).color(topColor.getRed(), topColor.getGreen(), topColor.getBlue(), topColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, maxZ).color(topColor.getRed(), topColor.getGreen(), topColor.getBlue(), topColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, minZ).color(topColor.getRed(), topColor.getGreen(), topColor.getBlue(), topColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, minZ).color(bottomColor.getRed(), bottomColor.getGreen(), bottomColor.getBlue(), bottomColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, minZ).color(topColor.getRed(), topColor.getGreen(), topColor.getBlue(), topColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, minZ).color(bottomColor.getRed(), bottomColor.getGreen(), bottomColor.getBlue(), bottomColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, minZ).color(topColor.getRed(), topColor.getGreen(), topColor.getBlue(), topColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, maxZ).color(bottomColor.getRed(), bottomColor.getGreen(), bottomColor.getBlue(), bottomColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, maxZ).color(topColor.getRed(), topColor.getGreen(), topColor.getBlue(), topColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, maxZ).color(bottomColor.getRed(), bottomColor.getGreen(), bottomColor.getBlue(), bottomColor.getAlpha()).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, maxZ).color(topColor.getRed(), topColor.getGreen(), topColor.getBlue(), topColor.getAlpha()).endVertex();
        BufferUploader.drawWithShader(bufferBuilder.end());
        RenderSystem.lineWidth(1.0f);
        RenderSystem.disableBlend();
    }

    public static void drawFilledColoredBox(AABB aABB, PoseStack poseStack, Color topColor, Color bottomColor) {
        Matrix4f matrix4f = poseStack.last().pose();
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder bufferBuilder = tesselator.getBuilder();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        float minX = (float)aABB.minX;
        float minY = (float)aABB.minY;
        float minZ = (float)aABB.minZ;
        float maxX = (float)aABB.maxX;
        float maxY = (float)aABB.maxY;
        float maxZ = (float)aABB.maxZ;
        int topR = topColor.getRed();
        int topG = topColor.getGreen();
        int topB = topColor.getBlue();
        int topA = topColor.getAlpha();
        int botR = bottomColor.getRed();
        int botG = bottomColor.getGreen();
        int botB = bottomColor.getBlue();
        int botA = bottomColor.getAlpha();
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        bufferBuilder.vertex(matrix4f, minX, minY, maxZ).color(botR, botG, botB, botA).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, maxZ).color(botR, botG, botB, botA).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, maxZ).color(topR, topG, topB, topA).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, maxZ).color(topR, topG, topB, topA).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, minZ).color(botR, botG, botB, botA).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, minZ).color(topR, topG, topB, topA).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, minZ).color(topR, topG, topB, topA).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, minZ).color(botR, botG, botB, botA).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, minZ).color(botR, botG, botB, botA).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, maxZ).color(botR, botG, botB, botA).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, maxZ).color(topR, topG, topB, topA).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, minZ).color(topR, topG, topB, topA).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, minZ).color(botR, botG, botB, botA).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, minZ).color(topR, topG, topB, topA).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, maxZ).color(topR, topG, topB, topA).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, maxZ).color(botR, botG, botB, botA).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, minZ).color(topR, topG, topB, topA).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, maxZ).color(topR, topG, topB, topA).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, maxZ).color(topR, topG, topB, topA).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, minZ).color(topR, topG, topB, topA).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, minZ).color(botR, botG, botB, botA).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, minZ).color(botR, botG, botB, botA).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, maxZ).color(botR, botG, botB, botA).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, maxZ).color(botR, botG, botB, botA).endVertex();
        BufferUploader.drawWithShader(bufferBuilder.end());
        RenderSystem.disableBlend();
    }

    public static void drawBoxVerts(BufferBuilder bufferBuilder, Matrix4f matrix4f, AABB aABB) {
        float minX = (float)(aABB.minX - mc.getEntityRenderDispatcher().camera.getPosition().x());
        float minY = (float)(aABB.minY - mc.getEntityRenderDispatcher().camera.getPosition().y());
        float minZ = (float)(aABB.minZ - mc.getEntityRenderDispatcher().camera.getPosition().z());
        float maxX = (float)(aABB.maxX - mc.getEntityRenderDispatcher().camera.getPosition().x());
        float maxY = (float)(aABB.maxY - mc.getEntityRenderDispatcher().camera.getPosition().y());
        float maxZ = (float)(aABB.maxZ - mc.getEntityRenderDispatcher().camera.getPosition().z());
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        bufferBuilder.vertex(matrix4f, minX, minY, minZ).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, minZ).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, minZ).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, minZ).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, minZ).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, minZ).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, minZ).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, minZ).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, minZ).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, minZ).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, minY, maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, maxX, maxY, maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, minZ).endVertex();
        bufferBuilder.vertex(matrix4f, minX, minY, maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, maxZ).endVertex();
        bufferBuilder.vertex(matrix4f, minX, maxY, minZ).endVertex();
        BufferUploader.drawWithShader(bufferBuilder.end());
    }

    public static void enableBlend() {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
    }

    public static void disableBlend() {
        RenderSystem.disableBlend();
    }

    public static void drawTexture(ResourceLocation resourceLocation, PoseStack poseStack, float x, float y, float width, float height, float alpha, int color) {
        RenderUtil.drawTexture(mc.getTextureManager().getTexture(resourceLocation).getId(), poseStack, x, y, width, height, alpha, color);
    }

    public static void drawTexture(int textureId, PoseStack poseStack, float x, float y, float width, float height, float alpha, int color) {
        Matrix4f matrix4f = poseStack.last().pose();
        RenderHelper.setShaderColor(ColorUtil.withAlpha(color, alpha));
        if (textureId != -1) {
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, textureId);
        }
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder bufferBuilder = tesselator.getBuilder();
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        bufferBuilder.vertex(matrix4f, x, y, 0.0f).uv(0.0f, 0.0f).endVertex();
        bufferBuilder.vertex(matrix4f, x, y + height, 0.0f).uv(0.0f, 1.0f).endVertex();
        bufferBuilder.vertex(matrix4f, x + width, y + height, 0.0f).uv(1.0f, 1.0f).endVertex();
        bufferBuilder.vertex(matrix4f, x + width, y, 0.0f).uv(1.0f, 0.0f).endVertex();
        BufferUploader.drawWithShader(bufferBuilder.end());
        RenderHelper.resetShaderColor();
    }

    public static void drawShadow(PoseStack poseStack, float x, float y, float width, float height, int blurRadius, int color) {
        int cacheKey;
        x -= (float)blurRadius;
        y -= (float)blurRadius;
        if (!shadowCache.containsKey(cacheKey = (int)((width += (float)(blurRadius * 2)) * (height += (float)(blurRadius * 2)) + width * (float)blurRadius))) {
            BufferedImage bufferedImage = new BufferedImage((int)width, (int)height, 2);
            Graphics graphics = bufferedImage.getGraphics();
            graphics.setColor(new Color(-1));
            graphics.fillRect(blurRadius, blurRadius, (int)(width - (float)(blurRadius * 2)), (int)(height - (float)(blurRadius * 2)));
            graphics.dispose();
            GaussianBlur gaussianBlur = new GaussianBlur(blurRadius);
            BufferedImage blurredImage = gaussianBlur.filter(bufferedImage, null);
            shadowCache.put(cacheKey, new RenderUtil.ShadowTexture(blurredImage));
            return;
        }
        shadowCache.get(cacheKey).bind();
        RenderUtil.enableBlend();
        RenderUtil.drawTexture(-1, poseStack, x, y, width, height, (float)ColorUtil.getAlpha(color) / 255.0f, color);
        RenderUtil.disableBlend();
    }

    public static void registerTexture(ResourceLocationWrapper resourceLocationWrapper, BufferedImage bufferedImage) {
        try {
            ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
            ImageIO.write((RenderedImage)bufferedImage, (String)"png", (OutputStream)byteArrayOutputStream);
            byte[] pngBytes = byteArrayOutputStream.toByteArray();
            RenderUtil.registerTextureBytes(resourceLocationWrapper, pngBytes);
        } catch (Exception exception) {
            // empty catch block
        }
    }

    private static void registerTextureBytes(ResourceLocationWrapper resourceLocationWrapper, byte[] pngBytes) {
        try {
            ByteBuffer byteBuffer = BufferUtils.createByteBuffer(pngBytes.length).put(pngBytes);
            byteBuffer.flip();
            DynamicTexture dynamicTexture = new DynamicTexture(NativeImage.read(byteBuffer));
            mc.execute(() -> mc.getTextureManager().register(resourceLocationWrapper.get(), dynamicTexture));
        } catch (Exception exception) {
            // empty catch block
        }
    }

    public static int lerpColorHSB(int colorA, int colorB, float progress) {
        float[] hsbA = new float[3];
        float[] hsbB = new float[3];
        Color.RGBtoHSB(colorA >> 16 & 0xFF, colorA >> 8 & 0xFF, colorA & 0xFF, hsbA);
        Color.RGBtoHSB(colorB >> 16 & 0xFF, colorB >> 8 & 0xFF, colorB & 0xFF, hsbB);
        float hue = hsbA[0] + (hsbB[0] - hsbA[0]) * progress;
        float saturation = hsbA[1] + (hsbB[1] - hsbA[1]) * progress;
        float brightness = hsbA[2] + (hsbB[2] - hsbA[2]) * progress;
        int alpha = (int)((float)(colorA >> 24 & 0xFF) + (float)((colorB >> 24 & 0xFF) - (colorA >> 24 & 0xFF)) * progress);
        return alpha << 24 | Color.HSBtoRGB(hue, saturation, brightness) & 0xFFFFFF;
    }

    @Generated
    private RenderUtil() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }

    @Generated
    public static void setZLevel(float zLevelValue) {
        zLevel = zLevelValue;
    }

    static {
        textureTargetSupplier = Suppliers.memoize(() -> new TextureTarget(1920, 1024, false, Minecraft.ON_OSX));
        mainRenderTarget = mc.getMainRenderTarget();
        new Timer();
        blurFailed = false;
        blurFramePrepared = false;
        blurSourceReady = false;
        blurCaptureFrameId = Long.MIN_VALUE;
        zLevel = 0.0f;
    }
}
