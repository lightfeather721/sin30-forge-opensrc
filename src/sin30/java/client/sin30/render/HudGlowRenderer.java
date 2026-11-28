package client.sin30.render;

import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.PoseStack;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

/** Builds a HUD-only silhouette and applies the same two-pass bloom algorithm as ESP. */
public final class HudGlowRenderer {
    private static final String VERTEX_SOURCE = """
            #version 150
            in vec3 Position;
            in vec2 UV0;
            out vec2 TexCoord;

            void main() {
                gl_Position = vec4(Position, 1.0);
                TexCoord = UV0;
            }
            """;
    private static final String FRAGMENT_SOURCE = """
            #version 150
            in vec2 TexCoord;

            uniform sampler2D BeforeSampler;
            uniform sampler2D AfterSampler;
            uniform int DrawMode;
            uniform vec2 Resolution;
            uniform vec4 SurfaceRect;
            uniform float CornerRadius;
            uniform float SurfaceAlpha;

            out vec4 FragColor;

            void main() {
                if (DrawMode == 0) {
                    vec4 beforeColor = texture(BeforeSampler, TexCoord);
                    vec4 afterColor = texture(AfterSampler, TexCoord);
                    vec4 delta = abs(afterColor - beforeColor);
                    float difference = max(max(delta.r, delta.g), max(delta.b, delta.a));
                    float coverage = smoothstep(0.001, 0.012, difference);
                    if (coverage <= 0.0) discard;
                    FragColor = vec4(1.0, 1.0, 1.0, coverage);
                    return;
                }

                vec2 halfSize = SurfaceRect.zw * 0.5;
                vec2 center = SurfaceRect.xy + halfSize;
                float radius = min(CornerRadius, min(halfSize.x, halfSize.y));
                vec2 q = abs(TexCoord * Resolution - center) - halfSize + radius;
                float distance = length(max(q, vec2(0.0)))
                        + min(max(q.x, q.y), 0.0) - radius;
                float coverage = (1.0 - smoothstep(-1.0, 1.0, distance)) * SurfaceAlpha;
                if (coverage <= 0.0) discard;
                FragColor = vec4(1.0, 1.0, 1.0, coverage);
            }
            """;

    private static HudGlowRenderer activeCapture;

    private final Minecraft minecraft = Minecraft.getInstance();
    private final BlurFbo beforeTarget = new BlurFbo();
    private final BlurFbo afterTarget = new BlurFbo();
    private final BlurFbo maskTarget = new BlurFbo();
    private final GlowBloomShader bloomShader = new GlowBloomShader();
    private final List<GlowSurface> roundedSurfaces = new ArrayList<>();
    private int programId;
    private int vaoId;
    private int vboId;
    private int beforeSamplerUniform;
    private int afterSamplerUniform;
    private int drawModeUniform;
    private int resolutionUniform;
    private int surfaceRectUniform;
    private int cornerRadiusUniform;
    private int surfaceAlphaUniform;
    private int destinationFramebuffer;
    private final int[] destinationViewport = new int[4];
    private int width;
    private int height;
    private boolean initialized;
    private boolean valid;
    private boolean capturing;

    public static void captureRoundedSurface(PoseStack poseStack, float x, float y,
                                             float width, float height, float radius, float alpha) {
        HudGlowRenderer renderer = activeCapture;
        if (renderer == null || poseStack == null || width <= 0.0f || height <= 0.0f || alpha <= 0.001f) return;
        Matrix4f matrix = poseStack.last().pose();
        Vector3f topLeft = matrix.transformPosition(x, y, 0.0f, new Vector3f());
        Vector3f topRight = matrix.transformPosition(x + width, y, 0.0f, new Vector3f());
        Vector3f bottomLeft = matrix.transformPosition(x, y + height, 0.0f, new Vector3f());
        Vector3f bottomRight = matrix.transformPosition(x + width, y + height, 0.0f, new Vector3f());
        float minX = Math.min(Math.min(topLeft.x, topRight.x), Math.min(bottomLeft.x, bottomRight.x));
        float minY = Math.min(Math.min(topLeft.y, topRight.y), Math.min(bottomLeft.y, bottomRight.y));
        float maxX = Math.max(Math.max(topLeft.x, topRight.x), Math.max(bottomLeft.x, bottomRight.x));
        float maxY = Math.max(Math.max(topLeft.y, topRight.y), Math.max(bottomLeft.y, bottomRight.y));
        float scaleX = (maxX - minX) / width;
        float scaleY = (maxY - minY) / height;
        renderer.roundedSurfaces.add(new GlowSurface(minX, minY, maxX - minX, maxY - minY,
                radius * Math.min(scaleX, scaleY), Math.max(0.0f, Math.min(1.0f, alpha))));
    }

    public boolean begin(GuiGraphics graphics) {
        if (this.capturing || graphics == null || this.minecraft.getMainRenderTarget() == null) return false;
        this.initialize();
        if (!this.valid) return false;

        graphics.flush();
        BufferUploader.reset();
        this.width = Math.max(1, this.minecraft.getWindow().getWidth());
        this.height = Math.max(1, this.minecraft.getWindow().getHeight());
        this.beforeTarget.resize(this.width, this.height);
        this.afterTarget.resize(this.width, this.height);
        this.maskTarget.resize(this.width, this.height);
        this.destinationFramebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, this.destinationViewport);
        this.captureCurrentFramebuffer(this.beforeTarget);
        this.roundedSurfaces.clear();
        this.capturing = true;
        activeCapture = this;
        return true;
    }

    public void end(GuiGraphics graphics, float radius, float compression, float intensity) {
        if (!this.capturing) return;
        try {
            activeCapture = null;
            if (graphics != null) graphics.flush();
            BufferUploader.reset();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.destinationFramebuffer);
            GL11.glViewport(this.destinationViewport[0], this.destinationViewport[1],
                    this.destinationViewport[2], this.destinationViewport[3]);
            this.captureCurrentFramebuffer(this.afterTarget);
            this.buildMask();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.destinationFramebuffer);
            GL11.glViewport(this.destinationViewport[0], this.destinationViewport[1],
                    this.destinationViewport[2], this.destinationViewport[3]);
            this.bloomShader.render(this.maskTarget.getTextureId(), this.width, this.height,
                    radius, compression, intensity);
        } finally {
            activeCapture = null;
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.destinationFramebuffer);
            GL11.glViewport(this.destinationViewport[0], this.destinationViewport[1],
                    this.destinationViewport[2], this.destinationViewport[3]);
            this.capturing = false;
        }
    }

    private void captureCurrentFramebuffer(BlurFbo target) {
        int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, target.getTextureId());
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, this.width, this.height);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
        GL13.glActiveTexture(previousActiveTexture);
    }

    private void buildMask() {
        int previousFramebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int[] previousViewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, previousViewport);
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        boolean blendEnabled = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depthEnabled = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean scissorEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        int[] previousScissor = new int[4];
        GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, previousScissor);
        float[] previousClearColor = new float[4];
        GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, previousClearColor);

        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousTexture0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        int previousTexture1 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

        try {
            this.maskTarget.bind();
            this.maskTarget.clear();
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_BLEND);
            GL20.glUseProgram(this.programId);
            GL30.glBindVertexArray(this.vaoId);
            GL20.glUniform1i(this.beforeSamplerUniform, 0);
            GL20.glUniform1i(this.afterSamplerUniform, 1);
            GL20.glUniform1i(this.drawModeUniform, 0);
            GL20.glUniform2f(this.resolutionUniform, this.width, this.height);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.beforeTarget.getTextureId());
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.afterTarget.getTextureId());
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6);
            this.replaceRoundedSurfaces();
        } finally {
            GL11.glClearColor(previousClearColor[0], previousClearColor[1],
                    previousClearColor[2], previousClearColor[3]);
            GL11.glScissor(previousScissor[0], previousScissor[1], previousScissor[2], previousScissor[3]);
            if (scissorEnabled) GL11.glEnable(GL11.GL_SCISSOR_TEST); else GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture1);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture0);
            GL13.glActiveTexture(previousActiveTexture);
            if (blendEnabled) GL11.glEnable(GL11.GL_BLEND); else GL11.glDisable(GL11.GL_BLEND);
            if (depthEnabled) GL11.glEnable(GL11.GL_DEPTH_TEST); else GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL30.glBindVertexArray(previousVao);
            GL20.glUseProgram(previousProgram);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFramebuffer);
            GL11.glViewport(previousViewport[0], previousViewport[1], previousViewport[2], previousViewport[3]);
        }
    }

    private void replaceRoundedSurfaces() {
        if (this.roundedSurfaces.isEmpty()) return;
        float guiScaleX = (float) this.width / Math.max(1, this.minecraft.getWindow().getGuiScaledWidth());
        float guiScaleY = (float) this.height / Math.max(1, this.minecraft.getWindow().getGuiScaledHeight());

        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glClearColor(0.0f, 0.0f, 0.0f, 0.0f);
        for (GlowSurface surface : this.roundedSurfaces) {
            PixelSurface pixel = this.toPixels(surface, guiScaleX, guiScaleY);
            int x = Math.max(0, (int) Math.floor(pixel.x) - 2);
            int y = Math.max(0, (int) Math.floor(pixel.y) - 2);
            int right = Math.min(this.width, (int) Math.ceil(pixel.x + pixel.width) + 2);
            int top = Math.min(this.height, (int) Math.ceil(pixel.y + pixel.height) + 2);
            if (right <= x || top <= y) continue;
            GL11.glScissor(x, y, right - x, top - y);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        }
        GL11.glDisable(GL11.GL_SCISSOR_TEST);

        GL20.glUniform1i(this.drawModeUniform, 1);
        for (GlowSurface surface : this.roundedSurfaces) {
            PixelSurface pixel = this.toPixels(surface, guiScaleX, guiScaleY);
            GL20.glUniform4f(this.surfaceRectUniform, pixel.x, pixel.y, pixel.width, pixel.height);
            GL20.glUniform1f(this.cornerRadiusUniform, pixel.radius);
            GL20.glUniform1f(this.surfaceAlphaUniform, surface.alpha);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6);
        }
    }

    private PixelSurface toPixels(GlowSurface surface, float scaleX, float scaleY) {
        float x = surface.x * scaleX;
        float width = surface.width * scaleX;
        float height = surface.height * scaleY;
        float y = this.height - (surface.y + surface.height) * scaleY;
        return new PixelSurface(x, y, width, height, surface.radius * Math.min(scaleX, scaleY));
    }

    private void initialize() {
        if (this.initialized) return;
        this.initialized = true;
        int vertexShader = compileShader(GL20.GL_VERTEX_SHADER, VERTEX_SOURCE);
        int fragmentShader = compileShader(GL20.GL_FRAGMENT_SHADER, FRAGMENT_SOURCE);
        if (vertexShader == 0 || fragmentShader == 0) return;

        this.programId = GL20.glCreateProgram();
        GL20.glAttachShader(this.programId, vertexShader);
        GL20.glAttachShader(this.programId, fragmentShader);
        GL20.glBindAttribLocation(this.programId, 0, "Position");
        GL20.glBindAttribLocation(this.programId, 1, "UV0");
        GL20.glLinkProgram(this.programId);
        GL20.glDeleteShader(vertexShader);
        GL20.glDeleteShader(fragmentShader);
        if (GL20.glGetProgrami(this.programId, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) return;

        this.beforeSamplerUniform = GL20.glGetUniformLocation(this.programId, "BeforeSampler");
        this.afterSamplerUniform = GL20.glGetUniformLocation(this.programId, "AfterSampler");
        this.drawModeUniform = GL20.glGetUniformLocation(this.programId, "DrawMode");
        this.resolutionUniform = GL20.glGetUniformLocation(this.programId, "Resolution");
        this.surfaceRectUniform = GL20.glGetUniformLocation(this.programId, "SurfaceRect");
        this.cornerRadiusUniform = GL20.glGetUniformLocation(this.programId, "CornerRadius");
        this.surfaceAlphaUniform = GL20.glGetUniformLocation(this.programId, "SurfaceAlpha");
        this.vaoId = GL30.glGenVertexArrays();
        this.vboId = GL15.glGenBuffers();
        int previousVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousVbo = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        GL30.glBindVertexArray(this.vaoId);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, this.vboId);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer vertices = stack.mallocFloat(30);
            putVertex(vertices, -1.0f, -1.0f, 0.0f, 0.0f, 0.0f);
            putVertex(vertices, 1.0f, -1.0f, 0.0f, 1.0f, 0.0f);
            putVertex(vertices, 1.0f, 1.0f, 0.0f, 1.0f, 1.0f);
            putVertex(vertices, -1.0f, -1.0f, 0.0f, 0.0f, 0.0f);
            putVertex(vertices, 1.0f, 1.0f, 0.0f, 1.0f, 1.0f);
            putVertex(vertices, -1.0f, 1.0f, 0.0f, 0.0f, 1.0f);
            vertices.flip();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices, GL15.GL_STATIC_DRAW);
        }
        GL20.glEnableVertexAttribArray(0);
        GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, 20, 0L);
        GL20.glEnableVertexAttribArray(1);
        GL20.glVertexAttribPointer(1, 2, GL11.GL_FLOAT, false, 20, 12L);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, previousVbo);
        GL30.glBindVertexArray(previousVao);
        this.valid = true;
    }

    private static int compileShader(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            GL20.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }

    private static void putVertex(FloatBuffer buffer, float x, float y, float z, float u, float v) {
        buffer.put(x).put(y).put(z).put(u).put(v);
    }

    private record GlowSurface(float x, float y, float width, float height, float radius, float alpha) {}
    private record PixelSurface(float x, float y, float width, float height, float radius) {}
}
