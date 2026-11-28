package client.sin30.render.sin30;

import org.lwjgl.opengl.GL;
import static org.lwjgl.opengl.GL33.*;

/** Raw GL calls are restored exactly, keeping Minecraft's cached state consistent. Nestable. */
public final class Sin30GlState implements AutoCloseable {
    private static final int[] CAPS = {GL_BLEND, GL_DEPTH_TEST, GL_CULL_FACE, GL_SCISSOR_TEST,
            GL_STENCIL_TEST, GL_FRAMEBUFFER_SRGB, GL_RASTERIZER_DISCARD};
    private final boolean[] enabled = new boolean[CAPS.length];
    private final int program = glGetInteger(GL_CURRENT_PROGRAM), vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
    private final int buffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
    private final int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
    private final int renderbuffer = glGetInteger(GL_RENDERBUFFER_BINDING);
    private final int active = glGetInteger(GL_ACTIVE_TEXTURE);
    private final int[] textures, samplers, viewport = new int[4];
    private final int srcRgb = glGetInteger(GL_BLEND_SRC_RGB), dstRgb = glGetInteger(GL_BLEND_DST_RGB);
    private final int srcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA), dstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
    private final int eqRgb = glGetInteger(GL_BLEND_EQUATION_RGB), eqAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
    private final boolean depthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
    private final int depthFunc = glGetInteger(GL_DEPTH_FUNC);
    private final double[] depthRange = new double[2];
    private final int[] scissor = new int[4];
    private final int[] colorMask = new int[4];
    private final float[] clearColor = new float[4];
    private final double clearDepth = glGetDouble(GL_DEPTH_CLEAR_VALUE);
    private final int unpackBuffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
    private static final int[] UNPACK_KEYS = {GL_UNPACK_ALIGNMENT, GL_UNPACK_ROW_LENGTH, GL_UNPACK_SKIP_ROWS, GL_UNPACK_SKIP_PIXELS};
    private final int[] unpackValues = new int[UNPACK_KEYS.length];
    private final boolean samplerObjects = GL.getCapabilities().OpenGL33 || GL.getCapabilities().GL_ARB_sampler_objects;

    public Sin30GlState() {
        glGetIntegerv(GL_VIEWPORT, viewport);
        glGetIntegerv(GL_SCISSOR_BOX, scissor);
        glGetDoublev(GL_DEPTH_RANGE, depthRange);
        glGetIntegerv(GL_COLOR_WRITEMASK, colorMask);
        glGetFloatv(GL_COLOR_CLEAR_VALUE, clearColor);
        for (int i = 0; i < UNPACK_KEYS.length; i++) unpackValues[i] = glGetInteger(UNPACK_KEYS[i]);
        for (int i = 0; i < CAPS.length; i++) enabled[i] = glIsEnabled(CAPS[i]);
        int count = Math.min(16, glGetInteger(GL_MAX_TEXTURE_IMAGE_UNITS));
        textures = new int[count]; samplers = new int[count];
        for (int i = 0; i < count; i++) {
            glActiveTexture(GL_TEXTURE0 + i);
            textures[i] = glGetInteger(GL_TEXTURE_BINDING_2D);
            if (samplerObjects) samplers[i] = glGetIntegeri(GL_SAMPLER_BINDING, i);
        }
        glActiveTexture(active);
    }

    public static void prepare() {
        for (int capability : CAPS) glDisable(capability);
        glColorMask(true, true, true, true);
        glDepthMask(false);
    }

    public static void texture(int unit, int texture) {
        if (unit < 0 || unit >= Math.min(16, glGetInteger(GL_MAX_TEXTURE_IMAGE_UNITS)))
            throw new IllegalArgumentException("Texture unit: " + unit);
        glActiveTexture(GL_TEXTURE0 + unit);
        if (GL.getCapabilities().OpenGL33 || GL.getCapabilities().GL_ARB_sampler_objects) glBindSampler(unit, 0);
        glBindTexture(GL_TEXTURE_2D, texture);
    }

    static void prepareUpload() {
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
        glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
        glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
    }

    @Override public void close() {
        for (int i = 0; i < textures.length; i++) {
            glActiveTexture(GL_TEXTURE0 + i);
            glBindTexture(GL_TEXTURE_2D, textures[i]);
            if (samplerObjects) glBindSampler(i, samplers[i]);
        }
        glActiveTexture(active);
        glUseProgram(program);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
        for (int i = 0; i < UNPACK_KEYS.length; i++) glPixelStorei(UNPACK_KEYS[i], unpackValues[i]);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
        glBindRenderbuffer(GL_RENDERBUFFER, renderbuffer);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        glScissor(scissor[0], scissor[1], scissor[2], scissor[3]);
        glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
        glBlendEquationSeparate(eqRgb, eqAlpha);
        glDepthMask(depthMask);
        glDepthFunc(depthFunc); glDepthRange(depthRange[0], depthRange[1]);
        glColorMask(colorMask[0] != 0, colorMask[1] != 0, colorMask[2] != 0, colorMask[3] != 0);
        glClearColor(clearColor[0], clearColor[1], clearColor[2], clearColor[3]);
        glClearDepth(clearDepth);
        for (int i = 0; i < CAPS.length; i++) {
            if (enabled[i]) glEnable(CAPS[i]); else glDisable(CAPS[i]);
        }
    }
}
