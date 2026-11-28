package client.sin30.render.sin30;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;

/** A borrowed view of the current 1.20.1 target; never stores a stale game texture after resize. */
public final class Sin30Minecraft {
    private Sin30Minecraft() {}

    public static Sin30Framebuffer.Surface mainTarget() {
        RenderSystem.assertOnRenderThread();
        return surface(Minecraft.getInstance().getMainRenderTarget());
    }

    public static Sin30Framebuffer.Surface surface(RenderTarget target) {
        return new Sin30Framebuffer.Surface(target.frameBufferId, target.getColorTextureId(),
                Math.max(0, target.getDepthTextureId()), target.width, target.height);
    }

    /** Uploads 1.20.1 matrix and fog values for former fixed-function geometry shaders. */
    public static void sceneUniforms(Sin30Program program) {
        program.matrices(RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix());
        float start = RenderSystem.getShaderFogStart(), end = RenderSystem.getShaderFogEnd();
        program.uniform("Sin30FogColor", RenderSystem.getShaderFogColor());
        program.uniform("Sin30FogEnd", end);
        program.uniform("Sin30FogScale", 1.0f / Math.max(.0001f, end - start));
    }

    /** Entity render types mutate Minecraft caches as well as the GL driver. Restore both. */
    public static final class GameState implements AutoCloseable {
        private final Sin30GlState raw = new Sin30GlState();
        private final net.minecraft.client.renderer.ShaderInstance shader = RenderSystem.getShader();
        private final float[] color = RenderSystem.getShaderColor().clone();
        private final int[] textures = new int[12];
        private final int[] boundTextures = new int[12];
        private final int activeTexture = org.lwjgl.opengl.GL33.glGetInteger(org.lwjgl.opengl.GL33.GL_ACTIVE_TEXTURE);
        private final boolean blend = org.lwjgl.opengl.GL33.glIsEnabled(org.lwjgl.opengl.GL33.GL_BLEND);
        private final boolean depth = org.lwjgl.opengl.GL33.glIsEnabled(org.lwjgl.opengl.GL33.GL_DEPTH_TEST);
        private final boolean cull = org.lwjgl.opengl.GL33.glIsEnabled(org.lwjgl.opengl.GL33.GL_CULL_FACE);
        private final boolean scissor = org.lwjgl.opengl.GL33.glIsEnabled(org.lwjgl.opengl.GL33.GL_SCISSOR_TEST);
        private final int[] scissorBox = new int[4];
        private final boolean depthMask = org.lwjgl.opengl.GL33.glGetBoolean(org.lwjgl.opengl.GL33.GL_DEPTH_WRITEMASK);
        private final int depthFunc = org.lwjgl.opengl.GL33.glGetInteger(org.lwjgl.opengl.GL33.GL_DEPTH_FUNC);
        private final int src = org.lwjgl.opengl.GL33.glGetInteger(org.lwjgl.opengl.GL33.GL_BLEND_SRC_RGB);
        private final int dst = org.lwjgl.opengl.GL33.glGetInteger(org.lwjgl.opengl.GL33.GL_BLEND_DST_RGB);
        private final int srcA = org.lwjgl.opengl.GL33.glGetInteger(org.lwjgl.opengl.GL33.GL_BLEND_SRC_ALPHA);
        private final int dstA = org.lwjgl.opengl.GL33.glGetInteger(org.lwjgl.opengl.GL33.GL_BLEND_DST_ALPHA);
        public GameState() {
            org.lwjgl.opengl.GL33.glGetIntegerv(org.lwjgl.opengl.GL33.GL_SCISSOR_BOX, scissorBox);
            for (int i = 0; i < textures.length; i++) {
                textures[i] = RenderSystem.getShaderTexture(i);
                org.lwjgl.opengl.GL33.glActiveTexture(org.lwjgl.opengl.GL33.GL_TEXTURE0 + i);
                boundTextures[i] = org.lwjgl.opengl.GL33.glGetInteger(org.lwjgl.opengl.GL33.GL_TEXTURE_BINDING_2D);
            }
            org.lwjgl.opengl.GL33.glActiveTexture(activeTexture);
            com.mojang.blaze3d.vertex.BufferUploader.reset();
        }
        @Override public void close() {
            var current = RenderSystem.getShader();
            if (current != null) current.clear();
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            for (int i = 0; i < textures.length; i++) {
                RenderSystem.setShaderTexture(i, textures[i]);
                RenderSystem.activeTexture(org.lwjgl.opengl.GL33.GL_TEXTURE0 + i);
                RenderSystem.bindTexture(boundTextures[i]);
            }
            RenderSystem.activeTexture(activeTexture);
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            if (scissor) RenderSystem.enableScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
            else RenderSystem.disableScissor();
            RenderSystem.depthMask(depthMask); RenderSystem.depthFunc(depthFunc);
            RenderSystem.blendFuncSeparate(src, dst, srcA, dstA);
            com.mojang.blaze3d.vertex.BufferUploader.reset();
            raw.close();
        }
    }
}
