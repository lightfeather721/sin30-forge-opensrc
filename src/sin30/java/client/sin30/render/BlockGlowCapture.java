package client.sin30.render;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import client.sin30.utils.render.RenderUtil;

/**
 * Captures block silhouettes for the same Sin30 bloom pass used by ESP.
 *
 * The entity implementation feeds the bloom shader an opaque outline/silhouette
 * texture.  Feeding it only a DEBUG_LINES AABB made the source one pixel wide
 * on modern core profiles (glLineWidth is effectively ignored), so the exact
 * same bloom settings produced a much weaker result for beds and chests.  A
 * filled silhouette plus an edge pass gives the shader the same source density
 * while the second bloom pass still removes the source pixels and leaves only
 * the glowing perimeter.
 */
public final class BlockGlowCapture {
    private final Minecraft minecraft = Minecraft.getInstance();
    private TextureTarget target;
    private boolean ready;

    public int capture(PoseStack poseStack, Iterable<AABB> boxes, Color color) {
        return this.capture(poseStack, boxes, color, true);
    }

    /**
     * Captures one color group.  When append is true the existing bloom source
     * is preserved so callers can compose multiple colored groups in one pass.
     */
    public int capture(PoseStack poseStack, Iterable<AABB> boxes, Color color, boolean clearTarget) {
        return this.capture(poseStack, boxes, color, clearTarget, true);
    }

    /**
     * Captures a color group and optionally adds the crisp edge source used by
     * modules that want a bright perimeter. BedESP passes false to keep its
     * output as a soft glow without a visible outline.
     */
    public int capture(PoseStack poseStack, Iterable<AABB> boxes, Color color,
                       boolean clearTarget, boolean includeEdge) {
        if (poseStack == null || boxes == null || color == null) {
            this.ready = false;
            return 0;
        }
        int width = Math.max(1, this.minecraft.getWindow().getWidth());
        int height = Math.max(1, this.minecraft.getWindow().getHeight());
        this.ensureTarget(width, height);

        int previousFramebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int[] previousViewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, previousViewport);
        boolean depthEnabled = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blendEnabled = GL11.glIsEnabled(GL11.GL_BLEND);
        int rendered = 0;
        if (clearTarget) {
            this.ready = false;
            this.target.setClearColor(0.0f, 0.0f, 0.0f, 0.0f);
            this.target.clear(Minecraft.ON_OSX);
        }
        this.target.bindWrite(false);
        try {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            float red = color.getRed() / 255.0f;
            float green = color.getGreen() / 255.0f;
            float blue = color.getBlue() / 255.0f;
            for (AABB box : boxes) {
                if (box == null) continue;
                AABB expanded = box.inflate(0.006);

                // Match ESP's dense outline source.  The solid pass is only
                // written into the off-screen bloom target; it is discarded
                // by GlowBloomShader on the final pass, so it does not fill
                // the game view.
                RenderSystem.setShaderColor(red, green, blue, 0.92f);
                RenderUtil.drawSolidBox(expanded, poseStack);

                if (includeEdge) {
                    // Keep a crisp perimeter in the source for narrow blocks
                    // and corners where the filled silhouette has little area.
                    RenderSystem.setShaderColor(red, green, blue, 1.0f);
                    RenderUtil.drawOutlineBox(expanded, poseStack);
                }
                rendered++;
            }
            this.ready = this.ready || rendered > 0;
            return rendered;
        } finally {
            RenderSystem.lineWidth(1.0f);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.depthMask(true);
            if (depthEnabled) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (blendEnabled) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFramebuffer);
            GL11.glViewport(previousViewport[0], previousViewport[1], previousViewport[2], previousViewport[3]);
        }
    }

    public boolean isReady() {
        return this.ready && this.target != null;
    }

    public int getTextureId() {
        return this.target == null ? 0 : this.target.getColorTextureId();
    }

    public int getWidth() {
        return this.target == null ? 0 : this.target.width;
    }

    public int getHeight() {
        return this.target == null ? 0 : this.target.height;
    }

    public void clearReady() {
        this.ready = false;
    }

    public void close() {
        this.ready = false;
        if (this.target != null) {
            this.target.destroyBuffers();
            this.target = null;
        }
    }

    private void ensureTarget(int width, int height) {
        if (this.target == null) {
            this.target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
        } else if (this.target.width != width || this.target.height != height) {
            this.target.resize(width, height, Minecraft.ON_OSX);
        }
    }
}

