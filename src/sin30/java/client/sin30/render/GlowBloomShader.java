package client.sin30.render;

import com.mojang.logging.LogUtils;
import java.nio.FloatBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;

/**
 * Minecraft 1.20.1 port of Sin30 6.9.5's two-pass Gaussian bloom shader.
 */
public final class GlowBloomShader {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_RADIUS = 30;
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

            uniform sampler2D DiffuseSampler;
            uniform sampler2D OriginalSampler;
            uniform vec2 TexelSize;
            uniform vec2 Direction;
            uniform float Radius;
            uniform float Kernel[31];
            uniform float Intensity;

            out vec4 FragColor;

            void main() {
                float sourceAlpha = texture(OriginalSampler, TexCoord).a;
                if (Direction.x == 0.0 && sourceAlpha > 0.0) {
                    discard;
                }

                vec4 kernel = texture(DiffuseSampler, TexCoord);
                vec4 pixelColor = kernel * Kernel[0];
                pixelColor.rgb *= pixelColor.a;

                for (int i = 0; i <= 30; ++i) {
                    if (float(i) > Radius) break;
                    vec2 offset = TexelSize * Direction * float(i);
                    vec4 left = texture(DiffuseSampler, TexCoord - offset);
                    vec4 right = texture(DiffuseSampler, TexCoord + offset);
                    left.rgb *= left.a;
                    right.rgb *= right.a;
                    pixelColor += (left + right) * Kernel[i];
                }

                pixelColor.rgb /= pixelColor.a;
                if (Direction.x == 0.0) pixelColor.a *= Intensity;
                FragColor = pixelColor;
            }
            """;

    private final BlurFbo horizontalTarget = new BlurFbo();
    private int programId;
    private int vaoId;
    private int vboId;
    private int diffuseSamplerUniform;
    private int originalSamplerUniform;
    private int texelSizeUniform;
    private int directionUniform;
    private int radiusUniform;
    private int kernelUniform;
    private int intensityUniform;
    private int cachedRadius = -1;
    private boolean initialized;
    private boolean valid;

    public boolean render(int sourceTexture, int width, int height, float radius, float compression) {
        return this.render(sourceTexture, width, height, radius, compression, 1.0f);
    }

    public boolean render(int sourceTexture, int width, int height, float radius, float compression,
                          float intensity) {
        this.initialize();
        if (!this.valid || sourceTexture == 0 || width <= 0 || height <= 0) return false;

        int effectiveRadius = Math.max(1, Math.min(MAX_RADIUS, Math.round(radius)));
        // The horizontal pass renders into a half resolution target and the vertical pass reads it
        // back with the bilinear filter, so the glow costs a quarter of the fragments for the same
        // screen space spread (the offsets are normalised texture coordinates, so neither pass
        // needs its radius rescaled).
        int targetWidth = Math.max(1, width / 2);
        int targetHeight = Math.max(1, height / 2);
        this.horizontalTarget.resize(targetWidth, targetHeight);

        int previousFramebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int[] previousViewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, previousViewport);
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        boolean blendEnabled = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depthEnabled = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        int blendSrcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int blendDstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int blendSrcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int blendDstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);

        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousTexture0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        int previousTexture1 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

        try {
            GL20.glUseProgram(this.programId);
            GL30.glBindVertexArray(this.vaoId);
            GL20.glUniform1i(this.diffuseSamplerUniform, 0);
            GL20.glUniform1i(this.originalSamplerUniform, 1);
            GL20.glUniform2f(this.texelSizeUniform, 1.0f / width, 1.0f / height);
            GL20.glUniform1f(this.radiusUniform, effectiveRadius);
            GL20.glUniform1f(this.intensityUniform, Math.max(0.0f, intensity));
            this.uploadKernel(effectiveRadius);

            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_SRC_ALPHA);
            this.horizontalTarget.bind();
            this.horizontalTarget.clear();
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, sourceTexture);
            GL20.glUniform2f(this.directionUniform, compression, 0.0f);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6);

            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFramebuffer);
            GL11.glViewport(previousViewport[0], previousViewport[1], previousViewport[2], previousViewport[3]);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.horizontalTarget.getTextureId());
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, sourceTexture);
            GL20.glUniform2f(this.directionUniform, 0.0f, compression);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6);
            return true;
        } finally {
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture1);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture0);
            GL13.glActiveTexture(previousActiveTexture);
            GL14.glBlendFuncSeparate(blendSrcRgb, blendDstRgb, blendSrcAlpha, blendDstAlpha);
            if (blendEnabled) GL11.glEnable(GL11.GL_BLEND); else GL11.glDisable(GL11.GL_BLEND);
            if (depthEnabled) GL11.glEnable(GL11.GL_DEPTH_TEST); else GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL30.glBindVertexArray(previousVao);
            GL20.glUseProgram(previousProgram);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFramebuffer);
            GL11.glViewport(previousViewport[0], previousViewport[1], previousViewport[2], previousViewport[3]);
        }
    }

    private void initialize() {
        if (this.initialized) return;
        this.initialized = true;
        int vertexShader = compileShader(GL20.GL_VERTEX_SHADER, VERTEX_SOURCE);
        int fragmentShader = compileShader(GL20.GL_FRAGMENT_SHADER, FRAGMENT_SOURCE);
        if (vertexShader == 0 || fragmentShader == 0) {
            if (vertexShader != 0) GL20.glDeleteShader(vertexShader);
            if (fragmentShader != 0) GL20.glDeleteShader(fragmentShader);
            return;
        }

        this.programId = GL20.glCreateProgram();
        GL20.glAttachShader(this.programId, vertexShader);
        GL20.glAttachShader(this.programId, fragmentShader);
        GL20.glBindAttribLocation(this.programId, 0, "Position");
        GL20.glBindAttribLocation(this.programId, 1, "UV0");
        GL20.glLinkProgram(this.programId);
        GL20.glDeleteShader(vertexShader);
        GL20.glDeleteShader(fragmentShader);
        if (GL20.glGetProgrami(this.programId, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            LOGGER.error("Sin30 bloom shader link failed: {}", GL20.glGetProgramInfoLog(this.programId));
            GL20.glDeleteProgram(this.programId);
            this.programId = 0;
            return;
        }

        this.diffuseSamplerUniform = GL20.glGetUniformLocation(this.programId, "DiffuseSampler");
        this.originalSamplerUniform = GL20.glGetUniformLocation(this.programId, "OriginalSampler");
        this.texelSizeUniform = GL20.glGetUniformLocation(this.programId, "TexelSize");
        this.directionUniform = GL20.glGetUniformLocation(this.programId, "Direction");
        this.radiusUniform = GL20.glGetUniformLocation(this.programId, "Radius");
        this.kernelUniform = GL20.glGetUniformLocation(this.programId, "Kernel");
        this.intensityUniform = GL20.glGetUniformLocation(this.programId, "Intensity");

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

    private void uploadKernel(int radius) {
        if (this.cachedRadius == radius) return;
        float[] weights = new float[MAX_RADIUS + 1];
        float sigma = radius / 2.0f;
        float sum = 0.0f;
        for (int i = 0; i < radius; i++) {
            float normalizedDistance = i / sigma;
            weights[i] = (float) (Math.exp(-0.5f * normalizedDistance * normalizedDistance)
                    / (sigma * 2.5066283f));
            sum += i == 0 ? weights[i] : weights[i] * 2.0f;
        }
        for (int i = 0; i < radius; i++) weights[i] /= sum;
        GL20.glUniform1fv(this.kernelUniform, weights);
        this.cachedRadius = radius;
    }

    public void close() {
        this.horizontalTarget.close();
        if (this.vboId != 0) {
            GL15.glDeleteBuffers(this.vboId);
            this.vboId = 0;
        }
        if (this.vaoId != 0) {
            GL30.glDeleteVertexArrays(this.vaoId);
            this.vaoId = 0;
        }
        if (this.programId != 0) {
            GL20.glDeleteProgram(this.programId);
            this.programId = 0;
        }
        this.initialized = false;
        this.valid = false;
        this.cachedRadius = -1;
    }

    private static int compileShader(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            LOGGER.error("Sin30 bloom shader compilation failed: {}", GL20.glGetShaderInfoLog(shader));
            GL20.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }

    private static void putVertex(FloatBuffer buffer, float x, float y, float z, float u, float v) {
        buffer.put(x).put(y).put(z).put(u).put(v);
    }
}
