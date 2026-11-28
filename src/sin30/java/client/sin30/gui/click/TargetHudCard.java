package client.sin30.gui.click;

import client.sin30.hud.HudLayout;
import client.sin30.hud.HudRenderer;
import client.sin30.modules.impl.ghost.NameProtect;
import client.sin30.modules.impl.render.TargetHUD;
import client.sin30.render.GlHelper;
import client.sin30.render.Renderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Target card rendered with the same material, fonts and editor bounds as the sin30 HUD. */
public final class TargetHudCard {
    public static final float WIDTH = 196.0f;
    public static final float HEIGHT = 52.0f;
    /** The editor/layout rectangle contains both the avatar and the information panel. */
    public static final float AVATAR_WIDTH = HEIGHT;
    public static final float AVATAR_GAP = 8.0f;
    public static final float AVATAR_X = 0.0f;
    public static final float PANEL_X = AVATAR_WIDTH + AVATAR_GAP;
    public static final float TOTAL_WIDTH = PANEL_X + WIDTH;
    private static final Object PREVIEW_SESSION = new Object();
    private static final TargetHealthRoll healthRoll = new TargetHealthRoll();
    private static final TargetDistanceRoll distanceRoll = new TargetDistanceRoll();

    private TargetHudCard() { }

    public static void resetAnimation() {
        healthRoll.clear();
        distanceRoll.clear();
    }

    public static HudLayout.Size size() { return new HudLayout.Size(TOTAL_WIDTH, HEIGHT); }

    public static void render(GuiGraphics graphics, HudRenderer.Widget widget) {
        Renderer.render(graphics, canvas -> {
            CanvasUiDraw draw = new CanvasUiDraw();
            draw.begin(canvas, graphics, false);
            draw.preparePanels();
            draw(draw, widget);
        });
    }

    static void draw(UiDraw draw, HudRenderer.Widget widget) {
        HudLayout.Bounds bounds = widget.bounds();
        TargetHUD module = TargetHUD.active();
        LivingEntity target = module == null ? null : module.currentTarget();
        // The editor deliberately renders a placeholder without a live KillAura target.
        // Keep that placeholder visible while preserving target/linger visibility in-game.
        boolean editorPreview = Minecraft.getInstance().screen instanceof HudEditorScreen
                || Minecraft.getInstance().screen instanceof TargetHudLayoutScreen;
        float visibility = module == null || target == null || editorPreview ? 1.0f : module.visibility();
        float alpha = (module == null ? 1.0f : module.opacity.getValue().floatValue() / 100.0f) * visibility;
        float health = target == null ? 12.0f : module.displayHealth(target);
        float maxHealth = target == null ? 20.0f : module.maxHealth(target);
        float healthPct = target == null || module == null
                ? Math.max(0.0f, Math.min(1.0f, health / Math.max(1.0f, maxHealth)))
                : module.healthProgress();
        float healthTrailPct = target == null || module == null ? healthPct : module.healthTrailProgress();
        TargetHealthRoll.Frame healthFrame = healthRoll.sample(health,
                target == null ? PREVIEW_SESSION : target, System.nanoTime());
        TargetDistanceRoll.Frame distanceFrame = distanceRoll.sample(
                target == null ? 3.0f : module.distance(target),
                target == null ? PREVIEW_SESSION : target, System.nanoTime());
        boolean avatar = module == null || module.element("Avatar");
        boolean name = module == null || module.element("Name");
        boolean healthText = module == null || module.element("Health");
        boolean distance = module == null || module.element("Distance");
        boolean status = module == null || module.element("Status");
        int accent = module == null ? UiTheme.ACCENT : module.accent.getValue();
        int textColor = UiTheme.LABEL;

        float unitScale = bounds.scale();
        float baseX = bounds.x(), baseY = bounds.y();
        Minecraft minecraft = Minecraft.getInstance();
        if (!editorPreview && module != null && target != null && module.position.is("World")) {
            TargetHUD.WorldFollowPoint follow = module.worldFollow(target, minecraft.getFrameTime(), unitScale);
            if (follow == null) return;
            baseX = follow.x() - TOTAL_WIDTH * unitScale * 0.5f;
            baseY = follow.y() - HEIGHT * unitScale * 0.5f;
        }

        try (UiDraw.Scope scope = draw.push()) {
            draw.translate(baseX, baseY);
            draw.scale(unitScale);
            draw.opacity(alpha);

            draw.shadow(AVATAR_X, 0.0f, AVATAR_WIDTH, HEIGHT, UiTheme.RADIUS, 12.0f, UiTheme.SHADOW);
            draw.shadow(PANEL_X, 0.0f, WIDTH, HEIGHT, UiTheme.RADIUS, 12.0f, UiTheme.SHADOW);
            draw.panel(AVATAR_X, 0.0f, AVATAR_WIDTH, HEIGHT, UiTheme.RADIUS, UiTheme.WINDOW, 1.0f);
            draw.panel(PANEL_X, 0.0f, WIDTH, HEIGHT, UiTheme.RADIUS, UiTheme.WINDOW, 1.0f);
            if (avatar) drawAvatar(draw, target, alpha, AVATAR_X);
            drawHealthLiquid(draw, PANEL_X, healthPct, healthTrailPct);
            draw.outline(AVATAR_X + 0.5f, 0.5f, AVATAR_WIDTH - 1.0f, HEIGHT - 1.0f, UiTheme.RADIUS, 0.5f,
                    UiTheme.alpha(UiTheme.GROUP_BORDER, 0.7f));
            draw.outline(PANEL_X + 0.5f, 0.5f, WIDTH - 1.0f, HEIGHT - 1.0f, UiTheme.RADIUS, 0.5f,
                    UiTheme.alpha(UiTheme.GROUP_BORDER, 0.7f));

            float contentX = PANEL_X + 10.0f;
            String displayName = target == null ? "Target" : NameProtect.protect(target.getName().getString());
            if (name) draw.textMid(UiTheme.fit(displayName, UiTheme.targetName(), TOTAL_WIDTH - contentX - 76.0f), contentX, 13.0f,
                    UiTheme.targetName(), textColor);
            if (healthText) {
                healthFrame.draw(draw, TOTAL_WIDTH - 10.0f, 28.0f, UiTheme.health(), UiTheme.TITLE);
            }
            if (distance) {
                float available = Math.max(48.0f, TOTAL_WIDTH - contentX - 78.0f);
                distanceFrame.draw(draw, contentX, 28.0f, UiTheme.label(), UiTheme.LABEL, available);
            }
            if (status) {
                String state = target == null ? "Even" : module.status(target);
                draw.textMid(state, contentX, 40.0f, UiTheme.small(), accent);
            }
        }
    }

    public static float liquidBoundary(float ratio) {
        float value = Math.max(0.0f, Math.min(1.0f, ratio));
        return 1.0f + value * (WIDTH - 2.0f);
    }

    private static void drawHealthLiquid(UiDraw draw, float panelX, float ratio, float trailRatio) {
        float boundary = liquidBoundary(ratio);
        float trailBoundary = liquidBoundary(trailRatio);
        float left = 1.0f;
        float top = 1.0f;
        float bottom = HEIGHT - 1.0f;
        float rowHeight = 1.25f;
        int liquidTop = UiTheme.mix(UiTheme.ACCENT, 0xFFFFA09A, 0.18f);
        int liquidBottom = UiTheme.mix(UiTheme.ACCENT_DIM, 0xFF7A2527, 0.16f);
        try (UiDraw.Scope clip = draw.clip(panelX + 1.0f, 1.0f, WIDTH - 2.0f, HEIGHT - 2.0f)) {
            // The trailing fill keeps the previous health edge visible while the foreground
            // fill catches up. This makes both damage and healing read as a transition.
            for (float y = top; y < bottom; y += rowHeight) {
                float normalizedY = (y - top) / (bottom - top);
                float trailWidth = trailBoundary - left;
                if (trailWidth > 0.0f) {
                    int trail = UiTheme.mix(UiTheme.ACCENT_DIM, 0xFFFFFFFF, 0.12f);
                    draw.rect(panelX + left, y, trailWidth, Math.min(rowHeight + 0.25f, bottom - y), 0.0f,
                            UiTheme.alpha(trail, 0.15f + normalizedY * 0.08f));
                }
                float fillWidth = boundary - left;
                if (fillWidth > 0.0f) {
                    float shade = 0.18f + normalizedY * 0.12f;
                    int liquid = UiTheme.mix(liquidTop, liquidBottom, normalizedY);
                    draw.rect(panelX + left, y, fillWidth, Math.min(rowHeight + 0.25f, bottom - y), 0.0f,
                            UiTheme.alpha(liquid, shade));
                }
            }
        }
    }

    private static void drawAvatar(UiDraw draw, LivingEntity target, float alpha, float panelX) {
        if (target instanceof AbstractClientPlayer player) {
            GlHelper.drawPlayerHeadRounded(player, panelX + 8.0f, 8.0f, 36.0f, 36.0f, alpha, 5.0f);
            return;
        }
        if (draw instanceof CanvasUiDraw canvas && canvas.guiGraphics() != null && target != null) {
            draw.flush();
            InventoryScreen.renderEntityInInventoryFollowsMouse(canvas.guiGraphics(),
                    Math.round(panelX + AVATAR_WIDTH * 0.5f), 44, 36, 26.0f, 26.0f, target);
            return;
        }
        draw.rect(panelX + 8.0f, 8.0f, 36.0f, 36.0f, 5.0f, UiTheme.alpha(UiTheme.ACCENT_DIM, 0.22f));
        draw.icon(UiTheme.I_PLAYER, panelX + AVATAR_WIDTH * 0.5f, 26.0f, 16.0f, UiTheme.alpha(UiTheme.ICON, 0.8f));
    }
}
