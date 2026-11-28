package client.sin30.render.sin30;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import client.sin30.render.sin30.Sin30Framebuffer.Surface;
import org.joml.Matrix4f;
import static org.lwjgl.opengl.GL33.*;

/** Multi-pass counterparts of RenderSupport_098/104/150; settings remain shader uniforms. */
public final class Sin30Effects implements AutoCloseable {
    private final Sin30Render render;
    private final Map<String, Sin30Framebuffer> buffers = new LinkedHashMap<>();
    private boolean motionHistory;
    private int trailIndex;

    public Sin30Effects(Sin30Render render) { this.render = render; }

    private Sin30Framebuffer buffer(String name, int width, int height) {
        render.checkThread();
        Sin30Framebuffer buffer = buffers.computeIfAbsent(name, key -> new Sin30Framebuffer(false));
        buffer.resize(width, height);
        return buffer;
    }

    private void filter(String shader, Surface source, Surface output, Consumer<Sin30Program> uniforms) {
        render.pass(shader, output, Map.of("Sampler0", source.texture()), p -> {
            p.uniform("uSourceSize", source.width(), source.height());
            uniforms.accept(p);
        });
    }

    /** Snapshot once before the UI; both panels sample this frame without changing the scene. */
    public Surface preparePanelBlur(Surface scene) {
        render.checkThread();
        Surface half = buffer("panelHalf", Math.max(1, scene.width() / 2),
                Math.max(1, scene.height() / 2)).surface();
        Surface quarter = buffer("panelQuarter", Math.max(1, scene.width() / 4),
                Math.max(1, scene.height() / 4)).surface();
        // The first downsample reads the scene texture directly: the extra full resolution copy that
        // used to sit in front of it cost one screen sized blit per frame and changed nothing, since
        // the only consumer was this downsample and it writes to a different target.
        filter("sin30_fog_down", scene, half, p -> {});
        filter("sin30_fog_down", half, quarter, p -> {});
        filter("sin30_fog_up", quarter, half, p -> {});
        return half;
    }

    /** Local frosted rectangle in framebuffer pixels, with a top-left origin. */
    public void panel(Surface scene, Surface blurred, float x, float y, float width, float height,
                      float radius, int tint, float opacity) {
        panel(scene, blurred, x, y, width, height, radius, tint, opacity, new Matrix4f());
    }

    public void panel(Surface scene, Surface blurred, float x, float y, float width, float height,
                      float radius, int tint, float opacity, Matrix4f sceneProjection) {
        render.checkThread();
        if (width <= 0 || height <= 0 || opacity <= .001f) return;
        if (scene.texture() == blurred.texture()) throw new IllegalArgumentException("Panel reads its output");
        try (var state = new Sin30GlState()) {
            Sin30GlState.prepare();
            scene.bind();
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            var program = render.core("sin30_frost");
            program.bind();
            program.matrices(new Matrix4f(), new Matrix4f().ortho2D(0, scene.width(), scene.height(), 0));
            Sin30GlState.texture(0, blurred.texture());
            program.integer("Sampler0", 0);
            program.uniform("uResolution", scene.width(), scene.height());
            program.matrix("uSceneProjection", sceneProjection);
            program.uniform("uHalfExtents", width / 2, height / 2);
            float r = Math.max(0, Math.min(radius, Math.min(width, height) / 2));
            program.uniform("uCornerRadii", r, r, r, r);
            program.uniform("uPixel", 1);
            program.uniform("uTint", (tint >>> 24) / 255.0f);
            render.mesh().panel(x, y, width, height, tint, Math.min(1, opacity));
        }
    }

    /** Two independent images prevent sampling the destination and retain the previous frame. */
    public void motionBlur(Surface scene, float amount) {
        render.checkThread();
        var history = buffers.computeIfAbsent("motionHistory", key -> new Sin30Framebuffer(false));
        if (history.resize(scene.width(), scene.height())) motionHistory = false;
        var current = buffer("motionCurrent", scene.width(), scene.height());
        current.copyFrom(scene, false);
        if (!motionHistory) history.copyFrom(scene, false);
        render.pass("sin30_motion_blur", scene, Map.of("Sampler0", current.surface().texture(),
                "Sampler1", history.surface().texture()), p -> p.uniform("uAmount", amount));
        history.copyFrom(scene, false);
        motionHistory = true;
    }

    /** Dual-Kawase blur then a depth-aware tinted composite; camera/fog colours supplied by caller. */
    public void fog(Surface scene, int depthTexture, int levels, Consumer<Sin30Program> uniforms) {
        if (depthTexture <= 0 || levels < 1 || levels > 8) throw new IllegalArgumentException("Fog depth/levels");
        if (depthTexture == scene.depthTexture()) {
            var copy = buffers.computeIfAbsent("fogDepth", key -> new Sin30Framebuffer(true));
            copy.resize(scene.width(), scene.height());
            copy.copyFrom(scene, true);
            depthTexture = copy.surface().depthTexture();
        }
        Surface input = scene;
        for (int i = 0; i < levels; i++) {
            Surface output = buffer("fogDown" + i, Math.max(1, scene.width() >> (i + 1)),
                    Math.max(1, scene.height() >> (i + 1))).surface();
            filter("sin30_fog_down", input, output, p -> {});
            input = output;
        }
        for (int i = levels - 2; i >= 0; i--) {
            Surface output = buffers.get("fogDown" + i).surface();
            filter("sin30_fog_up", input, output, p -> {});
            input = output;
        }
        render.composite("sin30_fog_composite", scene, Map.of("BlurSampler", input.texture(),
                "DepthSampler", depthTexture), uniforms);
    }

    /** Separable mask expansion, smoothing, aurora shading and alpha composition onto the scene. */
    public void handAurora(Surface mask, Surface scene, float padding, float smooth, Consumer<Sin30Program> uniforms) {
        Surface input = mask;
        for (int i = 0; i < 4; i++) {
            Surface output = buffer("aurora" + i, mask.width(), mask.height()).surface();
            final int pass = i;
            filter(i < 2 ? "sin30_hand_expand" : "sin30_hand_smooth", input, output, p -> {
                p.uniform("uDirection", pass % 2 == 0 ? 1 : 0, pass % 2 == 0 ? 0 : 1);
                p.uniform(pass < 2 ? "uPadding" : "uRadius", pass < 2 ? padding : smooth);
            });
            input = output;
        }
        Surface shaded = buffer("auroraShaded", mask.width(), mask.height()).surface();
        Surface smoothed = input;
        filter("sin30_hand_aurora", input, shaded, p -> {
            p.uniform("uMaskSize", smoothed.width(), smoothed.height());
            p.uniform("uOutSize", scene.width(), scene.height());
            uniforms.accept(p);
        });
        render.composite("sin30_hand_blit", scene, Map.of("Sampler0", shaded.texture()), p -> {});
    }

    /** Trail feedback/proximity simulation, down/up smoothing, then scene composition. */
    public void handTrail(Surface hand, Surface scene, float blur, Consumer<Sin30Program> simulation,
                          Consumer<Sin30Program> composition) {
        var snapshot = buffer("trailScene", scene.width(), scene.height());
        snapshot.copyFrom(scene, false);
        Surface mask = buffer("trailMask", hand.width(), hand.height()).surface();
        filter("sin30_trail_mask", hand, mask, p -> {});
        Surface near = buffer("trailNear", 64, 36).surface();
        filter("sin30_trail_near", mask, near, p -> p.uniform("uOutSize", near.width(), near.height()));
        Surface previous = buffer("trailHistory" + trailIndex, hand.width(), hand.height()).surface();
        Surface next = buffer("trailHistory" + (1 - trailIndex), hand.width(), hand.height()).surface();
        render.pass("sin30_trail_step", next, Map.of("PrevSampler", previous.texture(), "SceneSampler",
                snapshot.surface().texture(), "MaskSampler", mask.texture(), "NearSampler", near.texture()), p -> {
            p.uniform("uOutSize", next.width(), next.height());
            simulation.accept(p);
        });
        trailIndex = 1 - trailIndex;
        Surface blurred = next;
        for (int i = 0; i < 4; i++) {
            Surface output = buffer("trailBlur" + i, hand.width(), hand.height()).surface();
            final float radius = blur * (i == 1 || i == 2 ? 2 : 1);
            filter(i < 2 ? "sin30_trail_down" : "sin30_trail_up", blurred, output, p -> p.uniform("uBlur", radius));
            blurred = output;
        }
        render.pass("sin30_trail_smoke", scene, Map.of("SceneSampler", snapshot.surface().texture(),
                "SmokeSampler", blurred.texture(), "MaskSampler", mask.texture()), p -> {
            p.uniform("uMaskSize", mask.width(), mask.height());
            composition.accept(p);
        });
    }

    public void resetHistory() {
        render.checkThread();
        buffers.values().forEach(Sin30Framebuffer::clear);
        motionHistory = false; trailIndex = 0;
    }

    @Override public void close() {
        render.checkThread();
        buffers.values().forEach(Sin30Framebuffer::close);
        buffers.clear(); motionHistory = false; trailIndex = 0;
    }
}
