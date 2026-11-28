package client.sin30.render.sin30;

import java.nio.ByteBuffer;
import static org.lwjgl.opengl.GL33.*;

/** Owned RGBA target with an optional sampleable depth attachment (RenderSupport_108 port). */
public final class Sin30Framebuffer implements AutoCloseable {
    public record Surface(int framebuffer, int texture, int depthTexture, int width, int height) {
        public Surface {
            if (width < 1 || height < 1) throw new IllegalArgumentException("Invalid target size");
        }
        public void bind() {
            glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
            glViewport(0, 0, width, height);
        }
    }

    private final boolean depth;
    private Surface surface;

    public Sin30Framebuffer(boolean depth) { this.depth = depth; }

    public Surface surface() {
        if (surface == null) throw new IllegalStateException("Unallocated framebuffer");
        return surface;
    }

    public boolean resize(int width, int height) {
        width = Math.max(1, width); height = Math.max(1, height);
        if (surface != null && width == surface.width() && height == surface.height()) return false;
        try (var state = new Sin30GlState()) {
            close();
            Sin30GlState.prepareUpload();
            int framebuffer = glGenFramebuffers();
            int texture = texture(width, height, false);
            int depthTexture = depth ? texture(width, height, true) : 0;
            surface = new Surface(framebuffer, texture, depthTexture, width, height);
            surface.bind();
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            if (depth) glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depthTexture, 0);
            int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
            if (status != GL_FRAMEBUFFER_COMPLETE) {
                close();
                throw new IllegalStateException("Sin30 framebuffer status 0x" + Integer.toHexString(status));
            }
            clear();
        }
        return true;
    }

    private static int texture(int width, int height, boolean depth) {
        int texture = glGenTextures();
        Sin30GlState.texture(0, texture);
        glTexImage2D(GL_TEXTURE_2D, 0, depth ? GL_DEPTH_COMPONENT24 : GL_RGBA8, width, height, 0,
                depth ? GL_DEPTH_COMPONENT : GL_RGBA, depth ? GL_FLOAT : GL_UNSIGNED_BYTE, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, depth ? GL_NEAREST : GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, depth ? GL_NEAREST : GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        return texture;
    }

    public void clear() {
        try (var state = new Sin30GlState()) {
            surface().bind();
            glDisable(GL_SCISSOR_TEST);
            glColorMask(true, true, true, true);
            glDepthMask(true);
            glClearColor(0, 0, 0, 0);
            glClearDepth(1);
            glClear(GL_COLOR_BUFFER_BIT | (depth ? GL_DEPTH_BUFFER_BIT : 0));
        }
    }

    public void copyFrom(Surface input, boolean copyDepth) {
        if (copyDepth && (!depth || input.depthTexture() == 0)) throw new IllegalArgumentException("Missing depth attachment");
        try (var state = new Sin30GlState()) {
            glDisable(GL_SCISSOR_TEST);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, input.framebuffer());
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, surface().framebuffer());
            glBlitFramebuffer(0, 0, input.width(), input.height(), 0, 0, surface.width(), surface.height(),
                    GL_COLOR_BUFFER_BIT | (copyDepth ? GL_DEPTH_BUFFER_BIT : 0), copyDepth ? GL_NEAREST : GL_LINEAR);
        }
    }

    @Override public void close() {
        if (surface == null) return;
        glDeleteFramebuffers(surface.framebuffer());
        glDeleteTextures(surface.texture());
        if (surface.depthTexture() != 0) glDeleteTextures(surface.depthTexture());
        surface = null;
    }
}
