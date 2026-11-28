package client.sin30.render.esp;

import client.sin30.modules.impl.render.GlowESP;
import client.sin30.render.sin30.*;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import java.util.Map;
import static org.lwjgl.opengl.GL33.*;

/** Separate color AND depth keep every rotated body part in front of the ClickGUI. */
public final class EntityPreview implements AutoCloseable {
    private final Sin30Render library;
    private final Sin30Framebuffer color = new Sin30Framebuffer(true);
    private final Sin30Glow glow;
    private final EntitySilhouette silhouette = new EntitySilhouette();
    /**
     * Preview rendering runs once per ClickGUI frame.  Keeping the buffer source
     * alive is required here: BufferBuilder owns native memory and allocating a
     * fallback plus one builder per RenderType on every frame eventually exhausts
     * MemoryTracker even though the Java heap remains mostly empty.
     */
    private PreviewCapture capture;
    public EntityPreview(Sin30Render library) { this.library = library; this.glow = new Sin30Glow(library); }

    public void draw(GuiGraphics graphics, float feetX, float feetY, float height, float yaw, float lookX, float lookY,
                     boolean showGlow) {
        Minecraft mc = Minecraft.getInstance();
        LivingEntity entity = mc.player;
        if (entity == null) return;
        graphics.flush();
        var main = Sin30Minecraft.mainTarget();
        color.resize(main.width(), main.height()); color.clear();
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
        int[] clip = new int[4]; glGetIntegerv(GL_SCISSOR_BOX, clip);
        float body = entity.yBodyRot, rotation = entity.getYRot(), pitch = entity.getXRot();
        float head = entity.yHeadRot, oldHead = entity.yHeadRotO;
        var dispatcher = mc.getEntityRenderDispatcher();
        Quaternionf camera = new Quaternionf(dispatcher.cameraOrientation());
        boolean previousPreview = EntitySilhouette.previewing;
        float angleY = (float)Math.atan(lookY / 40) * 20;
        Quaternionf tilt = new Quaternionf().rotationX((float)Math.toRadians(angleY));
        PoseStack poses = modelPose(graphics.pose().last().pose(), feetX, feetY, height, tilt);
        try (var state = new Sin30Minecraft.GameState()) {
            EntitySilhouette.previewing = true;
            entity.yBodyRot = 180 + yaw;
            entity.setYRot(180 + yaw + (float)Math.atan(lookX / 40) * 20);
            entity.yHeadRot = entity.getYRot(); entity.yHeadRotO = entity.getYRot(); entity.setXRot(-angleY);
            dispatcher.overrideCameraOrientation(new Quaternionf(tilt).conjugate());
            Lighting.setupForEntityInInventory();
            color.surface().bind(); glDisable(GL_SCISSOR_TEST);
            EntityRenderer<? super LivingEntity> renderer = dispatcher.getRenderer(entity);
            if (capture == null) capture = new PreviewCapture(color.surface());
            else capture.output = color.surface();
            MultiBufferSource source = type -> capture.buffers.getBuffer(capture.wrap(type));
            try { renderer.render(entity, 0, 1, poses, source, LightTexture.FULL_BRIGHT); }
            finally { capture.buffers.endBatch(); }
            GlowESP module = GlowESP.active();
            if (showGlow && module != null) {
                silhouette.begin(glow.begin(main.width(), main.height()));
                silhouette.render(entity, 0, 1, poses, module.target(GlowESP.Target.SELF).color.getValue());
                glow.compose(color.surface(), false, true, module.bloomRadius.getValue().floatValue(), 40.0f,
                        (System.nanoTime() % 1000000000000L) / 1e9f);
            }
        } finally {
            EntitySilhouette.previewing = previousPreview;
            entity.yBodyRot=body; entity.setYRot(rotation); entity.setXRot(pitch); entity.yHeadRot=head; entity.yHeadRotO=oldHead;
            dispatcher.overrideCameraOrientation(camera);
            Lighting.setupFor3DItems();
        }
        library.composite("sin30_hand_blit", main, Map.of("Sampler0", color.surface().texture()), p -> {
            // The fullscreen library clears scissor for effects; the preview belongs to the GUI's clip.
            if (scissor) { glEnable(GL_SCISSOR_TEST); glScissor(clip[0], clip[1], clip[2], clip[3]); }
        });
    }

    static PoseStack modelPose(Matrix4f guiPose, float feetX, float feetY, float height, Quaternionf tilt) {
        PoseStack poses = new PoseStack();
        poses.mulPoseMatrix(new Matrix4f(guiPose));
        poses.translate(feetX, feetY, 50);
        float size = Math.max(12, height * .72f);
        // Match InventoryScreen: mirror positions without feeding a negative determinant
        // into PoseStack.scale's inverse-cube-root normal correction.
        poses.mulPoseMatrix(new Matrix4f().scaling(size, size, -size));
        poses.mulPose(new Quaternionf().rotationZ((float)Math.PI).mul(tilt));
        return poses;
    }

    private static final class PreviewCapture implements AutoCloseable {
        final Map<RenderType, RenderType> redirected = new java.util.IdentityHashMap<>();
        final Map<RenderType, BufferBuilder> fixedBuffers = new java.util.IdentityHashMap<>();
        final MultiBufferSource.BufferSource buffers = MultiBufferSource.immediateWithBuffers(
                fixedBuffers, new BufferBuilder(256));
        Sin30Framebuffer.Surface output;

        PreviewCapture(Sin30Framebuffer.Surface output) { this.output = output; }

        RenderType wrap(RenderType type) {
            return redirected.computeIfAbsent(type, key -> {
                PreviewType wrapped = new PreviewType(key, this);
                // ItemRenderer combines the base and foil consumers for enchanted items.
                // A separate builder per wrapped type keeps both consumers valid.
                fixedBuffers.put(wrapped, new BufferBuilder(Math.max(256, key.bufferSize())));
                return wrapped;
            });
        }

        @Override public void close() {
            try { buffers.endBatch(); } catch (RuntimeException ignored) { }
            fixedBuffers.clear();
            redirected.clear();
        }
    }

    private static final class PreviewType extends RenderType {
        PreviewType(RenderType original, PreviewCapture capture) {
            super("sin30_preview", original.format(), original.mode(), original.bufferSize(), false, false, () -> {
                original.setupRenderState(); capture.output.bind(); glDisable(GL_SCISSOR_TEST);
            }, original::clearRenderState);
        }
    }
    @Override public void close() {
        if (capture != null) { capture.close(); capture = null; }
        color.close(); glow.close();
    }
}
