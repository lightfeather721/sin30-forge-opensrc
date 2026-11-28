package client.sin30.render.esp;

import client.sin30.render.sin30.Sin30Framebuffer.Surface;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import java.util.IdentityHashMap;
import java.util.Map;
import static org.lwjgl.opengl.GL33.*;

/** Alpha-tested entity geometry, armor included, drawn into our own depth buffer. */
public final class EntitySilhouette {
    public static boolean capturing, previewing;
    /*
     * ItemRenderer requests two consumers for a foil stack: the glint pass and
     * the item-sheet pass.  immediate(BufferBuilder) gives every unknown type
     * the same fallback builder.  The second request then ends the first type
     * while both consumers still write, so an enchanted ItemEntity loses its
     * mask (and can poison the whole GlowESP pass).  Keep a dedicated builder
     * per wrapped RenderType, matching HudItemRenderer and EntityPreview.
     */
    private Capture capture;
    private Surface output;

    public void begin(Surface output) {
        this.output = output;
        // BufferBuilder owns native memory; retain the Capture between frames.
        // Rebuilding it for every render pass eventually exhausts MemoryTracker.
        if (capture == null) capture = new Capture(output);
        else capture.output = output;
    }
    /** Captures any vanilla entity renderer, including dropped ItemEntity geometry. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void render(Entity entity, float yaw, float partialTick, PoseStack poses, int color) {
        boolean previous = capturing;
        capturing = true;
        Capture active = capture == null ? (capture = new Capture(output)) : capture;
        try {
            MultiBufferSource source = type -> {
                /* ItemRenderer commonly exposes an item-sheet RenderType with
                 * no outline companion. Keep that type so alpha-tested item
                 * geometry still writes a colored mask for GlowESP. */
                VertexConsumer delegate = active.buffers.getBuffer(active.maskFor(type));
                return new MaskVertex(delegate, color);
            };
            EntityRenderer renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
            renderer.render(entity, yaw, partialTick, poses, source, LightTexture.FULL_BRIGHT);
        } finally {
            try { active.buffers.endBatch(); } finally { capturing = previous; }
        }
    }

    /**
     * Buffer ownership for one mask pass.  The package-visible type is also a
     * regression seam: enchanted item rendering must keep foil and item-sheet
     * builders separate while their consumers are active at the same time.
     */
    static final class Capture {
        final Map<RenderType, BufferBuilder> fixedBuffers = new IdentityHashMap<>();
        final MultiBufferSource.BufferSource buffers = MultiBufferSource.immediateWithBuffers(
                fixedBuffers, new BufferBuilder(256));
        private final Map<RenderType, RenderType> types = new IdentityHashMap<>();
        private Surface output;

        Capture(Surface output) { this.output = output; }

        RenderType maskFor(RenderType type) {
            return types.computeIfAbsent(type, key -> {
                RenderType target = key.isOutline() ? key : key.outline().orElse(key);
                RenderType wrapped = new MaskType(target, this);
                fixedBuffers.put(wrapped, new BufferBuilder(Math.max(256, key.bufferSize())));
                return wrapped;
            });
        }
    }

    private static final class MaskType extends RenderType {
        MaskType(RenderType outline, Capture capture) {
            super("sin30_entity_mask", outline.format(), outline.mode(), outline.bufferSize(), false, false, () -> {
                outline.setupRenderState();
                capture.output.bind();
                glDisable(GL_SCISSOR_TEST);
                RenderSystem.enableDepthTest(); RenderSystem.depthFunc(GL_LEQUAL); RenderSystem.depthMask(true);
            }, outline::clearRenderState);
        }
    }

    private static final class MaskVertex implements VertexConsumer {
        private final VertexConsumer delegate;
        private final int color;
        private double x, y, z;
        private float u, v;
        private int overlayU, overlayV, lightU, lightV;
        private float normalX, normalY, normalZ;
        MaskVertex(VertexConsumer delegate, int color) { this.delegate = delegate; this.color = color; }
        @Override public VertexConsumer vertex(double x, double y, double z) { this.x=x; this.y=y; this.z=z; return this; }
        @Override public VertexConsumer color(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer uv(float u, float v) { this.u=u; this.v=v; return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { this.overlayU=u; this.overlayV=v; return this; }
        @Override public VertexConsumer uv2(int u, int v) { this.lightU=u; this.lightV=v; return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { this.normalX=x; this.normalY=y; this.normalZ=z; return this; }
        @Override public void defaultColor(int r, int g, int b, int a) { }
        @Override public void unsetDefaultColor() { }
        @Override public void endVertex() {
            if (delegate != null) {
                delegate.vertex(x, y, z)
                        .color((color >> 16) & 255, (color >> 8) & 255, color & 255, 255)
                        .uv(u, v).overlayCoords(overlayU, overlayV).uv2(lightU, lightV)
                        .normal(normalX, normalY, normalZ).endVertex();
            }
        }
    }
}
