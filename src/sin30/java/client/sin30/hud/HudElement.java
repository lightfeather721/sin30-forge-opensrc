package client.sin30.hud;

import lombok.Getter;
import lombok.Setter;
import client.sin30.event.impl.GlRenderEvent;
import client.sin30.event.impl.Render2DEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.utils.render.RenderUtil;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public abstract class HudElement
extends Module {
    private static final ThreadLocal<TextScaleContext> ACTIVE_TEXT_SCALE = new ThreadLocal<>();
    private static final ThreadLocal<String> ACTIVE_INTERNAL_PART = new ThreadLocal<>();
    private final Map<String, InternalTransform> internalParts = new LinkedHashMap<>();
    @Getter @Setter
    protected float x;
    @Getter @Setter
    protected float y;
    @Getter @Setter
    protected float width;
    @Getter @Setter
    protected float height;
    @Getter
    protected float scale = 1.0f;
    @Getter
    protected float textScale = 1.0f;
    @Getter @Setter
    protected float textOffsetX;
    @Getter @Setter
    protected float textOffsetY;
    @Getter
    protected float progressScale = 1.0f;
    @Getter @Setter
    protected float progressOffsetX;
    @Getter @Setter
    protected float progressOffsetY;
    @Getter @Setter
    private boolean dragging = false;
    @Getter @Setter
    private float dragOffsetX;
    @Getter @Setter
    private float dragOffsetY;
    private static final long HUD_TRANSITION_NANOS = 280_000_000L;
    private boolean hudAnimationInitialized;
    private boolean hudAnimationEnabled;
    private long hudTransitionStarted;
    private float hudTransitionFrom;
    private float hudVisibility;
    private float animatedHudWidth = Float.NaN;
    private long hudWidthFrameNanos;

    public HudElement(String string) {
        super(string, Category.RENDER);
    }

    protected HudElement(String name, Category category) {
        super(name, category);
    }

    public abstract void onRender2D(Render2DEvent var1, float var2, float var3);

    public abstract void onGlRender(GlRenderEvent var1, float var2, float var3);

    public abstract void onSettings();

    public void setScale(float scale) {
        this.scale = Math.max(0.5f, Math.min(2.0f, scale));
    }

    public void setTextScale(float value) {
        this.textScale = Math.max(0.5f, Math.min(2.5f, value));
    }

    public void setProgressScale(float value) {
        this.progressScale = Math.max(0.5f, Math.min(2.5f, value));
    }

    
    public boolean isScaleLocked() {
        return false;
    }

    public void resetInternalLayout() {
        this.textScale = 1.0f;
        this.textOffsetX = 0.0f;
        this.textOffsetY = 0.0f;
        this.progressScale = 1.0f;
        this.progressOffsetX = 0.0f;
        this.progressOffsetY = 0.0f;
        this.internalParts.values().forEach(InternalTransform::reset);
    }

    protected final void defineTextPart(String id) {
        this.internalParts.putIfAbsent(id, new InternalTransform(InternalPartType.TEXT));
    }

    protected final void defineProgressPart(String id) {
        this.internalParts.putIfAbsent(id, new InternalTransform(InternalPartType.PROGRESS));
    }

    
    protected final void renderTextPart(String id, Runnable renderer) {
        this.defineTextPart(id);
        String previous = ACTIVE_INTERNAL_PART.get();
        ACTIVE_INTERNAL_PART.set(id);
        try {
            renderer.run();
        } finally {
            if (previous == null) ACTIVE_INTERNAL_PART.remove();
            else ACTIVE_INTERNAL_PART.set(previous);
        }
    }

    public List<EditablePart> getEditableInternalParts() {
        if (this.internalParts.isEmpty()) {
            return List.of(new EditablePart("Text", InternalPartType.TEXT),
                    new EditablePart("Progress", InternalPartType.PROGRESS));
        }
        List<EditablePart> result = new ArrayList<>();
        this.internalParts.forEach((id, transform) -> result.add(new EditablePart(id, transform.type)));
        return result;
    }

    public float getInternalPartScale(String id, InternalPartType type) {
        InternalTransform transform = this.internalParts.get(id);
        if (transform != null && transform.type == type) return transform.scale;
        return type == InternalPartType.TEXT ? this.textScale : this.progressScale;
    }

    public float getInternalPartOffsetX(String id, InternalPartType type) {
        InternalTransform transform = this.internalParts.get(id);
        if (transform != null && transform.type == type) return transform.offsetX;
        return type == InternalPartType.TEXT ? this.textOffsetX : this.progressOffsetX;
    }

    public float getInternalPartOffsetY(String id, InternalPartType type) {
        InternalTransform transform = this.internalParts.get(id);
        if (transform != null && transform.type == type) return transform.offsetY;
        return type == InternalPartType.TEXT ? this.textOffsetY : this.progressOffsetY;
    }

    public void setInternalPartScale(String id, InternalPartType type, float value) {
        InternalTransform transform = this.internalParts.get(id);
        if (transform != null && transform.type == type) transform.scale = clampInternalScale(value);
        else if (type == InternalPartType.TEXT) this.setTextScale(value);
        else this.setProgressScale(value);
    }

    public void setInternalPartOffset(String id, InternalPartType type, float x, float y) {
        InternalTransform transform = this.internalParts.get(id);
        if (transform != null && transform.type == type) {
            transform.offsetX = x;
            transform.offsetY = y;
        } else if (type == InternalPartType.TEXT) {
            this.textOffsetX = x;
            this.textOffsetY = y;
        } else {
            this.progressOffsetX = x;
            this.progressOffsetY = y;
        }
    }

    
    public void restoreInternalPart(String id, InternalPartType type, float scale, float x, float y) {
        InternalTransform transform = this.internalParts.computeIfAbsent(id, ignored -> new InternalTransform(type));
        if (transform.type != type) return;
        transform.scale = clampInternalScale(scale);
        transform.offsetX = x;
        transform.offsetY = y;
    }

    public List<PersistedPart> getPersistedInternalParts() {
        List<PersistedPart> result = new ArrayList<>();
        this.internalParts.forEach((id, transform) -> result.add(new PersistedPart(
                id, transform.type, transform.scale, transform.offsetX, transform.offsetY)));
        return result;
    }

    private static float clampInternalScale(float value) {
        return Math.max(0.5f, Math.min(2.5f, value));
    }

    public static ProgressRect adjustActiveProgress(float x, float y, float width, float height) {
        return adjustActiveProgress(null, x, y, width, height);
    }

    public static ProgressRect adjustActiveProgress(String id, float x, float y, float width, float height) {
        TextScaleContext context = ACTIVE_TEXT_SCALE.get();
        if (context == null) return new ProgressRect(x, y, width, height);
        HudElement element = context.element;
        InternalTransform transform = id == null ? null : element.internalParts.get(id);
        float partScale = transform != null && transform.type == InternalPartType.PROGRESS
                ? transform.scale : element.progressScale;
        float offsetX = transform != null && transform.type == InternalPartType.PROGRESS
                ? transform.offsetX : element.progressOffsetX;
        float offsetY = transform != null && transform.type == InternalPartType.PROGRESS
                ? transform.offsetY : element.progressOffsetY;
        float scaledWidth = width * partScale;
        float scaledHeight = height * partScale;
        return new ProgressRect(
                x + offsetX - (scaledWidth - width) * 0.5f,
                y + offsetY - (scaledHeight - height) * 0.5f,
                scaledWidth,
                scaledHeight);
    }

    public record ProgressRect(float x, float y, float width, float height) {}
    public enum InternalPartType { TEXT, PROGRESS }
    public record EditablePart(String id, InternalPartType type) {}
    public record PersistedPart(String id, InternalPartType type, float scale, float offsetX, float offsetY) {}

    private static final class InternalTransform {
        private final InternalPartType type;
        private float scale = 1.0f;
        private float offsetX;
        private float offsetY;

        private InternalTransform(InternalPartType type) { this.type = type; }
        private void reset() { this.scale = 1.0f; this.offsetX = 0.0f; this.offsetY = 0.0f; }
    }

    public float getScaledWidth() {
        return this.width * this.scale;
    }

    public float getScaledHeight() {
        return this.height * this.scale;
    }

    public float getRenderX() {
        return this.x + (this.width - this.getScaledWidth()) * 0.5f;
    }

    public float getRenderY() {
        return this.y + (this.height - this.getScaledHeight()) * 0.5f;
    }

    public void setRenderX(float renderX) {
        this.x = renderX - (this.width - this.getScaledWidth()) * 0.5f;
    }

    public void setRenderY(float renderY) {
        this.y = renderY - (this.height - this.getScaledHeight()) * 0.5f;
    }

    public void clampToViewport(float viewportWidth, float viewportHeight) {
        float maxX = Math.max(0.0f, viewportWidth - this.getScaledWidth());
        float maxY = Math.max(0.0f, viewportHeight - this.getScaledHeight());
        this.setRenderX(Math.max(0.0f, Math.min(maxX, this.getRenderX())));
        this.setRenderY(Math.max(0.0f, Math.min(maxY, this.getRenderY())));
    }

    public final void render2DScaled(Render2DEvent event) {
        com.mojang.blaze3d.vertex.PoseStack pose = event.poseStack();
        pose.pushPose();
        float visibility = this.updateHudVisibility();
        this.applyScale(pose, visibility);
        try {
            this.onRender2D(event, this.x, this.y);
        } finally {
            pose.popPose();
        }
    }

    public final void renderGlScaled(GlRenderEvent event) {
        com.mojang.blaze3d.vertex.PoseStack guiPose = event.poseStack();
        com.mojang.blaze3d.vertex.PoseStack canvasPose = event.drawContext() != null
                ? event.drawContext().getPoseStack() : null;
        guiPose.pushPose();
        float visibility = this.updateHudVisibility();
        this.applyScale(guiPose, visibility);
        boolean separateCanvas = canvasPose != null && canvasPose != guiPose;
        if (separateCanvas) {
            canvasPose.pushPose();
            this.applyScale(canvasPose, visibility);
        }
        try {
            this.onGlRender(event, this.x, this.y);
        } finally {
            if (separateCanvas) canvasPose.popPose();
            guiPose.popPose();
        }
    }

    public static TextScaleContext getActiveTextScaleContext() {
        return ACTIVE_TEXT_SCALE.get();
    }

    private static void restoreTextScale(TextScaleContext previous) {
        if (previous == null) ACTIVE_TEXT_SCALE.remove();
        else ACTIVE_TEXT_SCALE.set(previous);
    }

    




    public static final class TextScaleContext {
        private final HudElement element;
        private final float visibility;

        private TextScaleContext(HudElement element, float visibility) {
            this.element = element;
            this.visibility = visibility;
        }

        public boolean isActive() {
            InternalTransform transform = this.activeTextTransform();
            float partScale = transform == null ? this.element.textScale : transform.scale;
            float offsetX = transform == null ? this.element.textOffsetX : transform.offsetX;
            float offsetY = transform == null ? this.element.textOffsetY : transform.offsetY;
            return Math.abs(this.element.scale - 1.0f) >= 0.001f
                    || Math.abs(partScale - 1.0f) >= 0.001f
                    || Math.abs(offsetX) >= 0.001f
                    || Math.abs(offsetY) >= 0.001f;
        }

        public float x() { return this.element.x; }
        public float y() { return this.element.y; }
        public float width() { return this.element.width; }
        public float height() { return this.element.height; }
        public float scale() { return this.element.scale; }
        public float textScale() {
            InternalTransform transform = this.activeTextTransform();
            return transform == null ? this.element.textScale : transform.scale;
        }
        public float textOffsetX() {
            InternalTransform transform = this.activeTextTransform();
            return transform == null ? this.element.textOffsetX : transform.offsetX;
        }
        public float textOffsetY() {
            InternalTransform transform = this.activeTextTransform();
            return transform == null ? this.element.textOffsetY : transform.offsetY;
        }

        private InternalTransform activeTextTransform() {
            String id = ACTIVE_INTERNAL_PART.get();
            InternalTransform transform = id == null ? null : this.element.internalParts.get(id);
            return transform != null && transform.type == InternalPartType.TEXT ? transform : null;
        }
    }

    private void applyScale(com.mojang.blaze3d.vertex.PoseStack pose, float visibility) {
        if (Math.abs(this.scale - 1.0f) >= 0.001f) {
            float centerX = this.x + this.width * 0.5f;
            float centerY = this.y + this.height * 0.5f;
            pose.translate(centerX, centerY, 0.0f);
            pose.scale(this.scale, this.scale, 1.0f);
            pose.translate(-centerX, -centerY, 0.0f);
        }
        float popScale = Math.max(0.001f, visibility);
        if (Math.abs(popScale - 1.0f) < 0.001f) return;
        float centerX = this.getHudAnimationCenterX();
        float centerY = this.getHudAnimationCenterY();
        pose.translate(centerX, centerY, 0.0f);
        pose.scale(popScale, popScale, 1.0f);
        pose.translate(-centerX, -centerY, 0.0f);
    }

    protected float getHudAnimationCenterX() {
        return this.x + this.width * 0.5f;
    }

    protected float getHudAnimationCenterY() {
        return this.y + this.height * 0.5f;
    }

    
    public final boolean shouldRenderHud() {
        return this.isEnabled() || this.hudVisibility > 0.002f;
    }

    private float updateHudVisibility() {
        if (false) {
            this.hudAnimationInitialized = true;
            this.hudAnimationEnabled = this.isEnabled();
            this.hudVisibility = 1.0f;
            return 1.0f;
        }
        long now = System.nanoTime();
        boolean enabled = this.isEnabled();
        if (!this.hudAnimationInitialized) {
            this.hudAnimationInitialized = true;
            this.hudAnimationEnabled = enabled;
            this.hudVisibility = 0.0f;
            this.hudTransitionFrom = 0.0f;
            this.hudTransitionStarted = now;
        } else if (enabled != this.hudAnimationEnabled) {
            this.hudVisibility = this.calculateHudVisibility(now);
            this.hudAnimationEnabled = enabled;
            this.hudTransitionFrom = this.hudVisibility;
            this.hudTransitionStarted = now;
        }
        this.hudVisibility = this.calculateHudVisibility(now);
        return this.hudVisibility;
    }

    private float calculateHudVisibility(long now) {
        float progress = Math.max(0.0f, Math.min(1.0f,
                (float)(now - this.hudTransitionStarted) / HUD_TRANSITION_NANOS));
        if (this.hudAnimationEnabled) {
            float shifted = progress - 1.0f;
            float eased = 1.0f + 2.70158f * shifted * shifted * shifted
                    + 1.70158f * shifted * shifted;
            return this.hudTransitionFrom + (1.0f - this.hudTransitionFrom) * eased;
        }
        float eased = progress * progress * progress;
        return Math.max(0.0f, this.hudTransitionFrom * (1.0f - eased));
    }

    
    protected final float animateHudWidth(float targetWidth) {
        targetWidth = Math.max(1.0f, targetWidth);
        if (false || Float.isNaN(this.animatedHudWidth)) {
            this.animatedHudWidth = targetWidth;
            this.hudWidthFrameNanos = System.nanoTime();
            return targetWidth;
        }
        long now = System.nanoTime();
        float deltaSeconds = this.hudWidthFrameNanos == 0L ? 1.0f / 60.0f
                : Math.min(0.1f, (now - this.hudWidthFrameNanos) / 1_000_000_000.0f);
        this.hudWidthFrameNanos = now;
        float follow = 1.0f - (float)Math.exp(-13.5f * deltaSeconds);
        this.animatedHudWidth += (targetWidth - this.animatedHudWidth) * follow;
        if (Math.abs(this.animatedHudWidth - targetWidth) < 0.05f) {
            this.animatedHudWidth = targetWidth;
        }
        return this.animatedHudWidth;
    }

    public boolean mousePressed(int mouseX, int mouseY, int button) {
        if (this.isHovered(mouseX, mouseY) && button == 0) {
            this.dragging = true;
            this.dragOffsetX = (float)mouseX - this.getRenderX();
            this.dragOffsetY = (float)mouseY - this.getRenderY();
            return true;
        }
        return false;
    }

    public void mouseDragged(int mouseX, int mouseY) {
        this.setRenderX((float)mouseX - this.dragOffsetX);
        this.setRenderY((float)mouseY - this.dragOffsetY);
    }

    public boolean isHovered(int mouseX, int mouseY) {
        return RenderUtil.isHovered(this.getRenderX(), this.getRenderY(),
                this.getScaledWidth(), this.getScaledHeight(), mouseX, mouseY);
    }

    public void stopDragging() {
        this.dragging = false;
    }
}
