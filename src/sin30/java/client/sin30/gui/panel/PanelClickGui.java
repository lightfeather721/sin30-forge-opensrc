package client.sin30.gui.panel;

import client.sin30.ClientBase;
import client.sin30.gui.click.Sin30ClickGui;
import client.sin30.modules.impl.render.ClickGui;
import client.sin30.render.esp.EntitySilhouette;
import client.sin30.render.sin30.Sin30Minecraft;
import client.sin30.render.sin30.Sin30Framebuffer;
import client.sin30.utils.misc.ReflectionUtil;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2d;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/**
 * Forge 1.20.1 adaptation of Panel-GUI's third-person screen capture, camera and plane picking.
 * Upstream: tastytrash/Panel-GUI, MIT; see assets/sin30/licenses/Panel-GUI.txt.
 * The normal Screen remains the owner of every widget and its saved layout.
 */
public final class PanelClickGui {
    private static Sin30ClickGui session;
    private static TextureTarget target;
    private static RenderTarget scene;
    private static final Matrix4f projection = new Matrix4f(), view = new Matrix4f();
    private static final Matrix4f quad = new Matrix4f(), clip = new Matrix4f();
    private static boolean perspective, picking, capturing, compositing, fallback;
    private static float progress, cameraBlend, fallbackProgress, anchorYaw, parallaxYaw, parallaxPitch;
    private static float dt = 1f / 60, aspect = 1;
    private static float captureX, captureY;
    private static long lastFrame;
    private static Vec3 screenCamera = Vec3.ZERO;

    private PanelClickGui() {}

    public static boolean isCapturing() { return capturing; }
    public static float captureOffsetX() { return capturing ? captureX : 0; }
    public static float captureOffsetY() { return capturing ? captureY : 0; }

    /** Called before vanilla updates the camera, including while the existing closing animation runs. */
    public static void beginFrame() {
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        dt = lastFrame == 0 ? 1f / 60 : Math.min(.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        perspective = false;
        ClickGui settings = ClickGui.INSTANCE;
        Sin30ClickGui current = mc.screen instanceof Sin30ClickGui gui ? gui : null;
        if (mc.level == null || mc.player == null || settings == null) {
            clearSession();
            return;
        }
        boolean wanted = current != null && settings.isThirdPerson() && !current.isClosing();
        if (session != current && wanted) {
            if (session == null) anchorYaw = mc.player.getYRot();
            session = current;
        }
        // The menu's own closing animation can finish before the configured camera transition.
        if (session == null) return;
        float duration = settings.transition.getValue().floatValue() / 1000;
        progress = advance(progress, wanted, duration);
        if (!wanted && progress == 0) clearSession();
    }

    private static float advance(float value, boolean target, float duration) {
        if (duration <= 0) return target ? 1 : 0;
        return Mth.clamp(value + (target ? dt : -dt) / duration, 0, 1);
    }

    private static void clearSession() {
        session = null;
        progress = cameraBlend = fallbackProgress = parallaxYaw = parallaxPitch = 0;
        perspective = picking = fallback = false;
    }

    public static boolean detached() { return session != null && cameraBlend > .05f; }

    /** Screen and camera offsets follow upstream's yaw-anchored coordinates, with eight clearance rays. */
    public static void applyCamera(Camera camera, Entity entity, float partialTick) {
        if (session == null || entity == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (camera != mc.gameRenderer.getMainCamera()) return;
        ClickGui s = ClickGui.INSTANCE;
        Vec3 player = new Vec3(Mth.lerp(partialTick, entity.xo, entity.getX()),
                Mth.lerp(partialTick, entity.yo, entity.getY()), Mth.lerp(partialTick, entity.zo, entity.getZ()));
        Vec3 eye = player.add(0, entity.getEyeHeight(), 0);
        double fov = s.autoFov.getValue() ? Math.max(30, mc.options.fov().get()) / 70.0 : 1;
        double distance = s.cameraDistance.getValue().doubleValue() * (1 + (1 / fov - 1) * .8);
        double side = s.cameraSide.getValue().doubleValue() * (1 + (1 / fov - 1) * -.3);
        if (s.mirror.getValue()) side = -side;
        double radians = Math.toRadians(anchorYaw);
        Vec3 desired = player.add(Math.sin(radians) * distance + Math.cos(radians) * side,
                s.cameraHeight.getValue().doubleValue(), -Math.cos(radians) * distance + Math.sin(radians) * side);
        Vec3 safe = clipCamera(entity, eye, desired);
        fallback = s.blockedFallback.getValue() && safe.distanceToSqr(desired) > .01;
        fallbackProgress = advance(fallbackProgress, fallback, .2f);
        float fallbackBlend = PanelGuiMath.ease(fallbackProgress), weight = PanelGuiMath.ease(progress);
        cameraBlend = weight * (1 - fallbackBlend);
        float nx = (float) (mc.mouseHandler.xpos() / Math.max(1, mc.getWindow().getScreenWidth()) * 2 - 1);
        float ny = (float) (mc.mouseHandler.ypos() / Math.max(1, mc.getWindow().getScreenHeight()) * 2 - 1);
        float smoothing = 1 - (float) Math.exp(-dt / .05);
        float targetYaw = s.parallax.getValue() ? Mth.clamp(nx, -1, 1) * 90 * s.mouseYaw.getValue().floatValue() : 0;
        float targetPitch = s.parallax.getValue() ? Mth.clamp(ny, -1, 1) * 180 * s.mousePitch.getValue().floatValue() : 0;
        parallaxYaw += (targetYaw - parallaxYaw) * smoothing;
        parallaxPitch += (targetPitch - parallaxPitch) * smoothing;
        Vec3 normal = camera.getPosition();
        Vec3 actual = normal.lerp(safe.lerp(eye, fallbackBlend), weight);
        float yaw = Mth.rotLerp(weight, camera.getYRot(), Mth.rotLerp(fallbackBlend, anchorYaw + parallaxYaw, entity.getYRot()));
        float pitch = Mth.lerp(weight, camera.getXRot(), Mth.lerp(fallbackBlend,
                s.cameraPitch.getValue().floatValue() + parallaxPitch, entity.getXRot()));
        ReflectionUtil.setCameraTransform(camera, actual, yaw, pitch);
        screenCamera = safe;
    }

    private static Vec3 clipCamera(Entity entity, Vec3 eye, Vec3 desired) {
        Vec3 delta = desired.subtract(eye);
        double distance = delta.length(), nearest = distance;
        if (distance < .001) return desired;
        for (int i = 0; i < 8; i++) {
            Vec3 offset = new Vec3(((i & 1) * 2 - 1) * .2, (((i >> 1) & 1) * 2 - 1) * .2,
                    (((i >> 2) & 1) * 2 - 1) * .2);
            Vec3 from = eye.add(offset);
            var hit = entity.level().clip(new ClipContext(from, desired.add(offset),
                    ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
            if (hit.getType() != HitResult.Type.MISS) nearest = Math.min(nearest, Math.max(0, from.distanceTo(hit.getLocation()) - .05));
        }
        return eye.add(delta.scale(nearest / distance));
    }

    /** Capture after world drawing; later GUI/HUD code replaces RenderSystem's perspective matrices. */
    public static void capturePerspective(PoseStack poses, Matrix4f worldProjection, Camera camera) {
        if (session == null) return;
        if (camera != Minecraft.getInstance().gameRenderer.getMainCamera()) return;
        projection.set(worldProjection);
        view.set(poses.last().pose());
        perspective = true;
        ClickGui s = ClickGui.INSTANCE;
        Minecraft mc = Minecraft.getInstance();
        aspect = (float) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        double yaw = Math.toRadians(anchorYaw);
        // Retain the original placement; dragging now supplies every positional adjustment.
        double side = -.6 * (s.mirror.getValue() ? -1 : 1);
        Vec3 center = screenCamera.add(-Math.sin(yaw) * s.screenDistance.getValue().doubleValue() + Math.cos(yaw) * side,
                -.4, Math.cos(yaw) * s.screenDistance.getValue().doubleValue() + Math.sin(yaw) * side);
        float planeYaw = -anchorYaw + s.screenYaw.getValue().floatValue() * (s.mirror.getValue() ? -1 : 1);
        float planePitch = s.screenPitch.getValue().floatValue();
        float size = s.screenScale.getValue().floatValue();
        if (s.autoFov.getValue()) size *= 1 + ((float) Math.pow(Math.max(30, mc.options.fov().get()) / 70.0, 1.2) - 1) * .82f;
        Quaternionf rotation = new Quaternionf().rotationYXZ((float) Math.toRadians(planeYaw),
                (float) Math.toRadians(planePitch), 0);
        if (fallbackProgress > 0) {
            // First-person fallback remains a panel plane facing the camera, with the same widgets.
            float blend = PanelGuiMath.ease(fallbackProgress);
            Vec3 firstPerson = camera.getPosition().add(Vec3.directionFromRotation(camera.getXRot(), camera.getYRot()).scale(1.5));
            center = center.lerp(firstPerson, blend);
            rotation.slerp(new Quaternionf().rotationYXZ((float) Math.toRadians(180 - camera.getYRot()),
                    (float) Math.toRadians(-camera.getXRot()), 0), blend);
            size = Mth.lerp(blend, size, 1.8f);
        }
        Vec3 relative = center.subtract(camera.getPosition());
        quad.translation((float) relative.x, (float) relative.y, (float) relative.z).rotate(rotation)
                .scale(size * (.75f + .25f * PanelGuiMath.ease(progress)));
        float guiWidth = (float) (mc.getWindow().getWidth() / mc.getWindow().getGuiScale());
        float guiHeight = (float) (mc.getWindow().getHeight() / mc.getWindow().getGuiScale());
        captureX = session.panelCaptureX(guiWidth);
        captureY = session.panelCaptureY(guiHeight);
        quad.translate(captureX / guiWidth * aspect, -captureY / guiHeight, 0);
        clip.set(projection).mul(view).mul(quad);
    }

    /** Keep every existing Sin30 pass, item renderer and model preview on the borrowed screen target. */
    public static boolean render(Sin30ClickGui gui, GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (session != gui || !perspective || capturing) { picking = false; return false; }
        Minecraft mc = Minecraft.getInstance();
        graphics.flush();
        Matrix4f oldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting oldSorting = RenderSystem.getVertexSorting();
        PoseStack modelView = RenderSystem.getModelViewStack();
        RenderTarget original = mc.getMainRenderTarget();
        try (var state = new Sin30Minecraft.GameState()) {
            if (target == null) {
                target = new TextureTarget(original.width, original.height, true, Minecraft.ON_OSX);
                target.setClearColor(0, 0, 0, 0);
                target.setFilterMode(GL11.GL_LINEAR);
            } else if (target.width != original.width || target.height != original.height) {
                target.resize(original.width, original.height, Minecraft.ON_OSX);
            }
            scene = original;
            capturing = true;
            picking = true;
            Vector2d mouse = mapPointer(gui, mouseX, mouseY);
            modelView.pushPose();
            try {
                RenderSystem.disableScissor();
                RenderSystem.colorMask(true, true, true, true);
                RenderSystem.depthMask(true);
                RenderSystem.disableDepthTest();
                target.clear(Minecraft.ON_OSX);
                target.bindWrite(true);
                ReflectionUtil.setInstanceField(mc, target, "mainRenderTarget", "net/minecraft/client/Minecraft");
                RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0,
                        (float) (mc.getWindow().getWidth() / mc.getWindow().getGuiScale()),
                        (float) (mc.getWindow().getHeight() / mc.getWindow().getGuiScale()), 0, 1000, 21000),
                        VertexSorting.ORTHOGRAPHIC_Z);
                modelView.setIdentity(); modelView.translate(0, 0, -11000);
                RenderSystem.applyModelViewMatrix();
                GuiGraphics isolated = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
                try { gui.renderFlat(isolated, (int) mouse.x, (int) mouse.y, partialTick); }
                finally { isolated.flush(); }
            } finally {
                capturing = false;
                scene = null;
                ReflectionUtil.setInstanceField(mc, original, "mainRenderTarget", "net/minecraft/client/Minecraft");
                original.bindWrite(true);
                modelView.popPose();
                RenderSystem.applyModelViewMatrix();
                RenderSystem.setProjectionMatrix(oldProjection, oldSorting);
            }
            drawPlane();
        }
        return true;
    }

    private static void drawPlane() {
        PoseStack modelView = RenderSystem.getModelViewStack();
        Matrix4f oldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        modelView.pushPose();
        try {
            modelView.setIdentity(); RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
            RenderSystem.disableDepthTest(); RenderSystem.depthMask(false);
            RenderSystem.disableCull(); RenderSystem.disableScissor();
            RenderSystem.enableBlend();
            // Screen capture contains premultiplied colour; multiplying its alpha a second time darkens edges.
            RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, target.getColorTextureId());
            Matrix4f pose = new Matrix4f(view).mul(quad);
            BufferBuilder buffer = Tesselator.getInstance().getBuilder();
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            buffer.vertex(pose, -aspect / 2, -.5f, 0).uv(0, 0).endVertex();
            buffer.vertex(pose, aspect / 2, -.5f, 0).uv(1, 0).endVertex();
            buffer.vertex(pose, aspect / 2, .5f, 0).uv(1, 1).endVertex();
            buffer.vertex(pose, -aspect / 2, .5f, 0).uv(0, 1).endVertex();
            compositing = true;
            try { BufferUploader.drawWithShader(buffer.end()); }
            finally { compositing = false; }
        } finally {
            modelView.popPose(); RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(oldProjection, sorting);
        }
    }

    public static Vector2d mapPointer(Sin30ClickGui gui, double x, double y) {
        if (session != gui || !picking) return new Vector2d(x, y);
        Vector2d result = PanelGuiMath.pick(clip, x, y, gui.width, gui.height, aspect);
        if (result == null) return new Vector2d(-1000000, -1000000);
        // Screen dimensions round up; the capture's ortho spans the exact fractional GUI size.
        var window = Minecraft.getInstance().getWindow();
        return result.mul(window.getWidth() / window.getGuiScale() / gui.width,
                window.getHeight() / window.getGuiScale() / gui.height).add(captureX, captureY);
    }

    /** Panel frosting samples the scene, while its result is composited into the isolated target. */
    public static Sin30Framebuffer.Surface panelScene() {
        return scene == null ? Sin30Minecraft.mainTarget() : Sin30Minecraft.surface(scene);
    }

    /** Map capture NDC to the final scene NDC before sampling the blurred world. */
    public static Matrix4f panelProjection() {
        return capturing ? new Matrix4f(clip).scale(aspect / 2, .5f, 1) : new Matrix4f();
    }

    public static void guiBlendFunc() {
        if (capturing) RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        else RenderSystem.defaultBlendFunc();
    }

    /** Called after ShaderInstance's JSON blend state, including buffered item/model/text draws. */
    public static void afterShaderApply() {
        if (compositing) {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        } else if (capturing && target != null
                && GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) == target.frameBufferId) {
            // Retain each render type's RGB factors (including glint); accumulate target coverage.
            RenderSystem.blendFuncSeparate(GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),
                    GL11.glGetInteger(GL14.GL_BLEND_DST_RGB), GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        }
    }

    public static boolean posing(Entity entity) {
        return detached() && entity == ClientBase.mc.player && !capturing
                && !EntitySilhouette.previewing && !EntitySilhouette.capturing;
    }

    public static float avatarYaw(boolean body) {
        ClickGui s = ClickGui.INSTANCE;
        float mirror = s.mirror.getValue() ? -1 : 1;
        return anchorYaw + mirror * (s.avatarYaw.getValue().floatValue()
                + (body ? s.avatarBody.getValue().floatValue() : Mth.clamp(parallaxYaw, -40, 40)));
    }

    public static float avatarPitch() { return Mth.clamp(parallaxPitch, -25, 25); }
    public static float cameraWeight() { return cameraBlend; }

    public static void reset() {
        clearSession();
        lastFrame = 0;
        if (target != null) { target.destroyBuffers(); target = null; }
    }
}
