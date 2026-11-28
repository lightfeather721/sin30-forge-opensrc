package client.sin30.gui.click;

import client.sin30.Sin30Client;
import client.sin30.render.DrawContext;
import client.sin30.render.FontRenderer;
import client.sin30.render.Paint;
import client.sin30.render.Path;
import client.sin30.render.Rectangle;
import client.sin30.render.RoundedRectangle;
import client.sin30.render.Texture;
import client.sin30.modules.Category;
import client.sin30.utils.misc.Assets;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Draws the imported vocabulary through sin30's existing render bridge. */
final class CanvasUiDraw extends UiDraw {
    private static final float TEXT_RISE = 3.75f;
    private DrawContext canvas;
    private GuiGraphics graphics;
    private client.sin30.render.sin30.Sin30Framebuffer.Surface panelScene;
    private boolean snap;
    private float tx, ty, s = 1.0f, alpha = 1.0f;
    private final Deque<float[]> saved = new ArrayDeque<>();
    private static final Map<Category, Texture> categoryTextures = new HashMap<>();

    void begin(DrawContext canvas, GuiGraphics graphics, boolean snap) {
        this.canvas = canvas; this.graphics = graphics; this.snap = snap;
        panelScene = null;
        tx = ty = 0.0f; s = alpha = 1.0f; saved.clear();
    }

    GuiGraphics guiGraphics() { return graphics; }

    private int color(int argb) {
        int a = (argb >>> 24) * Math.round(alpha * 255.0f) / 255;
        return (a << 24) | (argb & 0xFFFFFF);
    }
    private Paint paint(int argb) { return new Paint().setColor(color(argb)); }

    @Override void rect(float x, float y, float w, float h, float radius, int argb) {
        if (w > 0 && h > 0) canvas.drawRoundedRect(RoundedRectangle.ofXYWHR(x, y, w, h, radius), paint(argb));
    }
    @Override void triangle(float ax, float ay, float bx, float by, float cx, float cy, int argb) {
        try (Path path = new Path()) {
            path.moveTo(ax, ay).lineTo(bx, by).lineTo(cx, cy).closePath();
            canvas.drawPath(path, paint(argb));
        }
    }
    @Override void sector(float centerX, float centerY, float radius, float startAngle, float endAngle, int argb) {
        try (Path path = new Path()) {
            path.moveTo(centerX, centerY);
            int segments = Math.max(12, (int) Math.ceil(Math.abs(endAngle - startAngle) / 4.0f));
            for (int i = 0; i <= segments; i++) {
                float angle = (float) Math.toRadians(startAngle + (endAngle - startAngle) * i / segments);
                path.lineTo(centerX + (float) Math.cos(angle) * radius,
                        centerY + (float) Math.sin(angle) * radius);
            }
            path.closePath();
            canvas.drawPath(path, paint(argb));
        }
    }
    @Override void concaveArrow(float centerX, float centerY, float width, float height, int argb) {
        float half = width * 0.5f;
        float notch = width * 0.18f;
        float top = centerY - height * 0.5f;
        float shoulder = centerY + height * 0.22f;
        float notchY = centerY + height * 0.04f;
        float innerPoint = centerY + height * 0.24f;
        try (Path path = new Path()) {
            path.moveTo(centerX, top)
                    .lineTo(centerX + half, shoulder)
                    .lineTo(centerX + notch, notchY)
                    .lineTo(centerX, innerPoint)
                    .lineTo(centerX - notch, notchY)
                    .lineTo(centerX - half, shoulder)
                    .closePath();
            canvas.drawPath(path, paint(argb));
        }
    }
    @Override void outline(float x, float y, float w, float h, float radius, float width, int argb) {
        Paint p = paint(argb).setStrokeCap(Paint.StrokeCap.STROKE).setStrokeWidth(width);
        canvas.drawRoundedRect(RoundedRectangle.ofXYWHR(x, y, w, h, radius), p);
    }
    @Override void quad(float x, float y, float w, float h, int tl, int tr, int br, int bl) {
        Paint p = paint(tl).setGradCoords(new Paint.GradientCoords(x, y, x, y + h, color(tl), color(bl)));
        canvas.drawRectXYWH(x, y, w, h, p);
    }
    @Override void shadow(float x, float y, float w, float h, float radius, float sigma, int argb) {
        canvas.drawBlurredRoundedRect(RoundedRectangle.ofXYWHR(x, y, w, h, radius), 0, 0, sigma, 0, color(argb));
    }
    @Override void preparePanels() {
        if (graphics == null || Sin30Client.instance == null) return;
        if (!client.sin30.hud.HudRenderPass.panelBlurAllowed()) {
            panelScene = null;
            return;
        }
        graphics.flush();
        panelScene = client.sin30.hud.HudRenderPass.panelBlur(
                Sin30Client.instance.getSin30Effects(), client.sin30.gui.panel.PanelClickGui.panelScene());
    }
    @Override void panel(float x, float y, float w, float h, float radius, int tint, float opacity) {
        if (panelScene == null || Sin30Client.instance == null) {
            super.panel(x, y, w, h, radius, tint, opacity * client.sin30.hud.HudRenderPass.panelOpacity());
            return;
        }
        graphics.flush();
        var pose = canvas.getPoseStack().last().pose();
        var topLeft = pose.transformPosition(new org.joml.Vector3f(x, y, 0));
        var bottomRight = pose.transformPosition(new org.joml.Vector3f(x + w, y + h, 0));
        float pixels = (float) Minecraft.getInstance().getWindow().getGuiScale();
        float width = (bottomRight.x - topLeft.x) * pixels;
        float height = (bottomRight.y - topLeft.y) * pixels;
        Sin30Client.instance.getSin30Effects().panel(client.sin30.render.sin30.Sin30Minecraft.mainTarget(),
                panelScene, topLeft.x * pixels, topLeft.y * pixels, width, height,
                radius * width / w, tint, alpha * opacity,
                client.sin30.gui.panel.PanelClickGui.panelProjection());
    }
    @Override void text(String text, float x, float y, UiFont font, int argb) {
        if (text == null || text.isEmpty()) return;
        FontRenderer renderer = ((UiFont.Game) font).font();
        // UiDraw positions text boxes, while the imported layout's vertical centers were
        // authored against a baseline renderer.  Apply a small ascent correction so Google
        // Sans labels and Lucide icons land on the visual center of controls.
        float yWithBaseline = textY(y, renderer);
        canvas.drawString(text, snap ? Math.round(x) : x, snap ? Math.round(yWithBaseline) : yWithBaseline,
                renderer, paint(argb));
    }

    @Override void categoryIcon(Category category, float centerX, float centerY, float size, int argb) {
        Texture texture = categoryTextures.computeIfAbsent(category, value -> {
            String name = value.name().toLowerCase(Locale.ROOT);
            // Injected payload assets are classpath/extracted resources, not a Minecraft resource pack.
            try (var input = Assets.open("/assets/sin30/icons/categories/" + name + ".png")) {
                if (input == null) throw new IllegalStateException("Missing category icon: " + name);
                DynamicTexture uploaded = new DynamicTexture(NativeImage.read(input));
                uploaded.setFilter(true, false);
                ResourceLocation location = Minecraft.getInstance().getTextureManager().register("sin30_category_" + name, uploaded);
                return new Texture(location, 64, 64);
            } catch (IOException error) { throw new UncheckedIOException("Category icon: " + name, error); }
        });
        canvas.drawTexture(texture, Rectangle.ofXYWH(0, 0, 64, 64),
                Rectangle.ofXYWH(centerX - size * .5f, centerY - size * .5f + TEXT_ICON_OFFSET_Y, size, size), paint(argb));
    }

    @Override void effectIcon(net.minecraft.world.effect.MobEffect effect,
                              float x, float y, float size, int argb) {
        var sprite = Minecraft.getInstance().getMobEffectTextures().get(effect);
        // Normalized source coordinates avoid querying GPU texture dimensions for each row.
        canvas.drawTexture(new Texture(sprite.atlasLocation(), 1, 1),
                Rectangle.ofXYWH(sprite.getU0(), sprite.getV0(),
                        sprite.getU1() - sprite.getU0(), sprite.getV1() - sprite.getV0()),
                Rectangle.ofXYWH(x, y, size, size), paint(argb));
    }

    static float textBaselineOffset(FontRenderer renderer) {
        return renderer == null ? 0.0f : textBaselineOffset(renderer.getMetrics().ascent());
    }

    static float textY(float y, FontRenderer renderer) {
        return y + textBaselineOffset(renderer) - TEXT_RISE + TEXT_ICON_OFFSET_Y;
    }

    static float textBaselineOffset(float ascent) {
        return Math.max(0.0f, -ascent) * 0.2f;
    }
    @Override boolean player(float boxX, float boxY, float boxW, float boxH, float feetX, float feetY, float height, PlayerView view) {
        if (graphics == null) return false;
        Minecraft minecraft = Minecraft.getInstance();
        LivingEntity entity = minecraft == null ? null : minecraft.player;
        if (entity == null) return false;
        if (client.sin30.Sin30Client.instance == null) return false;
        client.sin30.Sin30Client.instance.getEntityPreview().draw(graphics, feetX, feetY, height,
                view.yaw(), view.lookX(), view.lookY(), view.esp() != ESP_NONE);
        return true;
    }
    @Override void item(ItemStack stack, float x, float y, float size) {
        if (graphics != null) HudItemRenderer.draw(graphics, stack, x, y, size, alpha);
    }
    @Override boolean playerInfo(client.sin30.render.esp.EspLayout.Bounds bounds) {
        var module = client.sin30.modules.impl.render.GlowESP.active();
        var player = Minecraft.getInstance().player;
        if (graphics == null || player == null || module == null || !module.isEnabled()) return false;
        client.sin30.render.esp.GlowEspRenderer.drawPlayerInfo(graphics, canvas, module, player, bounds, false);
        return true;
    }
    @Override void hud(client.sin30.hud.HudRenderer.Widget widget) {
        if (widget.type() == client.sin30.hud.HudLayout.Type.SCAFFOLD_COUNTER)
            ModuleStatusPanel.draw(this, widget, ModuleStatusPanel.preview());
        else if (widget.type() == client.sin30.hud.HudLayout.Type.SCOREBOARD)
            ScoreboardCard.draw(this, widget, ScoreboardCard.board(true));
        else if (widget.type() == client.sin30.hud.HudLayout.Type.PLAYTIME)
            PlaytimeCard.draw(this, widget, PlaytimeCard.time(true));
        else if (widget.type() == client.sin30.hud.HudLayout.Type.HOTKEYS)
            HotkeysCard.draw(this, widget, HotkeysCard.preview());
        else if (widget.type() == client.sin30.hud.HudLayout.Type.POTION_EFFECTS)
            PotionEffectsCard.draw(this, widget, PotionEffectsCard.preview());
        else if (widget.type() == client.sin30.hud.HudLayout.Type.TARGET_HUD)
            TargetHudCard.draw(this, widget);
        else if (widget.type() == client.sin30.hud.HudLayout.Type.MAP)
            MapHudCard.drawPreview(this, widget);
        else if (graphics != null) client.sin30.hud.HudRenderer.draw(graphics, widget);
    }
    @Override Scope push() {
        canvas.save(); saved.push(new float[]{tx, ty, s, alpha});
        return () -> { canvas.restore(); float[] state = saved.pop(); tx=state[0]; ty=state[1]; s=state[2]; alpha=state[3]; };
    }
    @Override void translate(float x, float y) { canvas.translate(x, y); tx += x * s; ty += y * s; }
    @Override void scale(float scale) { canvas.scale(scale, scale); s *= scale; }
    @Override void opacity(float value) { float v=Math.max(0, Math.min(1, value)); alpha *= v; }
    @Override Scope clip(float x, float y, float w, float h) { Scope scope=push(); canvas.clip(Rectangle.ofXYWH(x,y,w,h)); return scope; }
    private float gx(float x) { return tx + x*s; }
    private float gy(float y) { return ty + y*s; }
}
