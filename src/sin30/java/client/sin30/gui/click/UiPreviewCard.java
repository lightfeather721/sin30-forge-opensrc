package client.sin30.gui.click;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.awt.Color;
import java.util.List;
import java.util.Locale;

/**
 * The detached "Preview" panel: your own player model (your skin, armor and
 * held items) showing what the visual modules do to players. ESP draws its glow, or the plain
 * white outline without its shader, around the model's real silhouette; Nametags adds the tag
 * above the head. Drag to turn the model; it looks toward the cursor while you hover it.
 */
final class UiPreviewCard extends UiBox {
    static final float HEIGHT = 276.0f;
    private static final float BOTTOM_PAD = 24.0f;
    private static final float GLOW_RADIUS = 9.0f;

    /** Offline previews show every effect with stand-in data; the game always reads the modules. */
    static boolean demo;

    private final UiMotion x = new UiMotion(Float.NaN);
    private final UiMotion y = new UiMotion(Float.NaN);
    private final UiMotion lookX = new UiMotion(0.0f);
    private final UiMotion lookY = new UiMotion(0.0f);
    private float targetX, targetY;
    private float lastX, lastY, lastW;
    private boolean drawn;
    private float yaw = 22.0f, spin;
    private boolean dragging;
    private double dragX;

    @Override
    float targetHeight() {
        return HEIGHT;
    }

    @Override
    void place(float targetX, float targetY, boolean snap) {
        this.targetX = targetX;
        this.targetY = targetY;
        if (snap || Float.isNaN(x.value())) {
            x.snap(targetX);
            y.snap(targetY);
        }
    }

    @Override
    float targetY() {
        return targetY;
    }

    // ── State of the effects being previewed ────────────────────────────────

    private record Effects(boolean esp, boolean shader, boolean gradient, boolean nametags) {
    }

    private static Effects effects() {
        if (demo) return new Effects(true, true, true, true);
        var module = client.sin30.modules.impl.render.GlowESP.active();
        boolean enabled = module != null && module.isEnabled();
        return new Effects(enabled, enabled && module.mode.is("Glow"), false, enabled && module.names.getValue());
    }

    private static int themeColor(int index) {
        return index == 0 ? UiTheme.ACCENT : 0xFF8A6CFF;
    }

    // ── Drawing ─────────────────────────────────────────────────────────────

    @Override
    void render(UiContext ctx, float originX, float originY, float width, float viewTop, float viewBottom, float alpha) {
        float gx = originX + x.toward(targetX, ctx.dt, 16.0f);
        float gy = originY + y.toward(targetY, ctx.dt, 16.0f);
        lastX = gx;
        lastY = gy;
        lastW = width;
        drawn = gy + HEIGHT >= viewTop && gy <= viewBottom;
        if (!drawn) return;

        UiDraw draw = ctx.draw;
        draw.panel(gx, gy, width, HEIGHT, UiTheme.GROUP_RADIUS, UiTheme.WINDOW, alpha);
        draw.outline(gx, gy, width, HEIGHT, UiTheme.GROUP_RADIUS, 0.5f, UiTheme.alpha(UiTheme.GROUP_BORDER, alpha));

        // The screen remains alive for its closing animation; native model/item draws
        // do not inherit the canvas opacity, so stop them as soon as closing starts.
        if (ctx.gui.isClosing()) {
            dragging = false;
            spin = 0.0f;
            return;
        }

        Effects effects = effects();
        float areaX = gx + 6.0f, areaY = gy + 10.0f, areaW = width - 12.0f, areaH = HEIGHT - 10.0f - BOTTOM_PAD;
        // Leave headroom for the name tag and equipment row, the way they float in the world.
        LocalPlayer player = Minecraft.getInstance() == null ? null : Minecraft.getInstance().player;
        float actualHeight = Math.min(areaH - 74.0f, areaW * 1.1f);
        float feetX = gx + width * 0.5f;
        float playerFeetY = areaY + areaH - 42.0f;
        float playerH = actualHeight / (.72f * (player == null ? 1.8f : player.getBbHeight()));
        float headTop = playerFeetY - actualHeight;

        updatePose(ctx, areaX, areaY, areaW, areaH, feetX, playerFeetY - playerH * 0.9f);
        // A soft contact shadow grounds the model on the card.
        draw.shadow(feetX - playerH * 0.17f, playerFeetY - 1.5f, playerH * 0.34f, 3.0f, 1.5f, 5.0f,
                UiTheme.alpha(0x90000000, alpha));
        int esp = !effects.esp ? UiDraw.ESP_NONE : effects.shader ? UiDraw.ESP_GLOW : UiDraw.ESP_OUTLINE;
        int colorA = themeColor(0);
        int colorB = effects.gradient ? themeColor(1) : colorA;
        UiDraw.PlayerView view = new UiDraw.PlayerView(yaw, lookX.value(), lookY.value(), esp, colorA, colorB,
                GLOW_RADIUS);
        boolean shown = draw.player(areaX, areaY, areaW, areaH, feetX, playerFeetY, playerH, view);
        if (!shown) {
            draw.icon(UiTheme.I_PLAYER, feetX, areaY + areaH * 0.42f, 22.0f, UiTheme.alpha(0xFF2E2E2E, alpha));
            draw.textCenter(player == null ? "Join a world to preview" : "Preview unavailable", feetX,
                    areaY + areaH * 0.42f + 22.0f, UiTheme.small(), UiTheme.alpha(UiTheme.MUTED, alpha));
        }
        boolean info = draw.playerInfo(new client.sin30.render.esp.EspLayout.Bounds(feetX - actualHeight / 6,
                playerFeetY - actualHeight, actualHeight / 3, actualHeight));
        if (!info && effects.nametags && (player != null || demo)) {
            drawNametag(ctx, player, feetX, headTop - 7.0f, alpha);
        }
    }

    private void updatePose(UiContext ctx, float ax, float ay, float aw, float ah, float eyeX, float eyeY) {
        if (dragging) {
            // Holding still before letting go should not fling the model.
            spin *= (float) Math.exp(-ctx.dt * 18.0f);
        } else {
            yaw += spin * ctx.dt;
            spin *= (float) Math.exp(-ctx.dt * 3.5f);
            if (Math.abs(spin) < 0.5f) spin = 0.0f;
        }
        boolean hovered = !dragging && ctx.hovered(ax, ay, aw, ah);
        // Like the inventory screen: the head turns toward the cursor, a little.
        // InventoryScreen expects both offsets from the model's eye.  Its pitch component
        // already applies the screen-space inversion, so keep the same subtraction on Y.
        float targetLookX = hovered ? cursorOffset(eyeX, ctx.mouseX) : 0.0f;
        float targetLookY = hovered ? verticalCursorOffset(eyeY, ctx.mouseY) : 0.0f;
        lookX.toward(targetLookX, ctx.dt, 9.0f);
        lookY.toward(targetLookY, ctx.dt, 9.0f);
    }

    static float cursorOffset(float eye, float cursor) {
        return eye - cursor;
    }

    /** The inventory renderer's pitch sign is opposite to the GUI's screen Y direction. */
    static float verticalCursorOffset(float eye, float cursor) {
        return eye - cursor;
    }

    /** The in-world Nametags look: a dark label with name, health and distance, equipment above. */
    private void drawNametag(UiContext ctx, LocalPlayer player, float centerX, float bottom, float alpha) {
        UiDraw draw = ctx.draw;
        String name = player != null ? player.getName().getString() : "Steve";
        float health = player != null ? Math.max(0.0f, player.getHealth()) : 20.0f;
        float maxHealth = player != null ? Math.max(1.0f, player.getMaxHealth()) : 20.0f;
        float absorption = player != null ? Math.max(0.0f, player.getAbsorptionAmount()) : 0.0f;
        UiFont nameFont = UiTheme.label(), detailFont = UiTheme.small();
        String healthText = String.format(Locale.ROOT, "%.1f HP", health);
        String absorptionText = absorption > 0.0f ? String.format(Locale.ROOT, " +%.1f", absorption) : "";
        String distanceText = "0.0 m";
        float healthW = detailFont.width(healthText), absorptionW = detailFont.width(absorptionText);
        float detailsW = healthW + absorptionW + 9.0f + detailFont.width(distanceText);
        float w = Math.max(nameFont.width(name), detailsW) + 12.0f, h = 27.0f;
        float x = centerX - w * 0.5f, y = bottom - h;

        draw.shadow(x, y, w, h, 5.0f, 6.0f, UiTheme.alpha(0x70000000, alpha));
        draw.rect(x, y, w, h, 5.0f, UiTheme.alpha(0xD0121417, alpha));
        draw.outline(x, y, w, h, 5.0f, 0.5f, UiTheme.alpha(0x1FFFFFFF, alpha));
        boolean friend = false;
        draw.textCenter(name, centerX, y + 8.0f, nameFont, UiTheme.alpha(friend ? 0xFF55FF77 : 0xFFFFFFFF, alpha));
        float ratio = Math.max(0.0f, Math.min(1.0f, health / maxHealth));
        int healthColor = 0xFF000000 | (Color.HSBtoRGB(ratio / 3.0f, 0.65f, 1.0f) & 0xFFFFFF);
        float detailX = centerX - detailsW * 0.5f, detailY = y + 17.5f;
        draw.textMid(healthText, detailX, detailY, detailFont, UiTheme.alpha(healthColor, alpha));
        draw.textMid(absorptionText, detailX + healthW, detailY, detailFont, UiTheme.alpha(0xFFFFCF5C, alpha));
        draw.textMid(distanceText, detailX + healthW + absorptionW + 9.0f, detailY, detailFont,
                UiTheme.alpha(0xA5FFFFFF, alpha));
        float barW = w - 12.0f, barY = y + h - 3.5f;
        draw.rect(x + 6.0f, barY, barW, 1.5f, 0.75f, UiTheme.alpha(0x23FFFFFF, alpha));
        if (ratio > 0.0f) draw.rect(x + 6.0f, barY, barW * ratio, 1.5f, 0.75f, UiTheme.alpha(healthColor, alpha));

        // Equipment floats above the label. Items are drawn after the window at the end of the
        // frame, so they wait while a popup covers the card or the window is still fading in.
        if (player == null || alpha < 0.98f || ctx.gui.popupOver(lastX, lastY, lastW, HEIGHT)) return;
        List<ItemStack> equipment = List.of(player.getMainHandItem(), player.getItemBySlot(EquipmentSlot.HEAD),
                player.getItemBySlot(EquipmentSlot.CHEST), player.getItemBySlot(EquipmentSlot.LEGS),
                player.getItemBySlot(EquipmentSlot.FEET), player.getOffhandItem());
        if (equipment.stream().allMatch(ItemStack::isEmpty)) return;
        float size = 11.0f, step = 13.0f;
        float startX = centerX - (step * (equipment.size() - 1) + size) * 0.5f, itemY = y - size - 3.0f;
        for (int i = 0; i < equipment.size(); i++) {
            float itemX = startX + i * step;
            ItemStack stack = equipment.get(i);
            if (stack.isEmpty()) draw.rect(itemX + 3.5f, itemY + 5.0f, 4.0f, 1.5f, 0.75f, UiTheme.alpha(0x41B9C3CF, alpha));
            else draw.item(stack, itemX, itemY, size);
        }
    }

    // ── Input ───────────────────────────────────────────────────────────────

    @Override
    boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        if (!drawn || !UiContext.inside(mx, my, lastX, lastY, lastW, HEIGHT)) return false;
        if (button != 0) return true;
        if (my < lastY + HEIGHT - BOTTOM_PAD) {
            dragging = true;
            dragX = mx;
            spin = 0.0f;
        }
        return true;
    }

    @Override
    void mouseDragged(UiContext ctx, double mx, double my) {
        if (!dragging) return;
        float delta = (float) (mx - dragX);
        dragX = mx;
        float rotation = -delta * 1.6f;
        yaw += rotation;
        // Remember how fast it was turning so letting go keeps it spinning briefly.
        spin = ctx.dt > 0.0f ? rotation / Math.max(ctx.dt, 1.0f / 240.0f) * 0.6f : 0.0f;
        spin = Math.max(-720.0f, Math.min(720.0f, spin));
    }

    @Override
    void mouseReleased() {
        dragging = false;
    }

    @Override
    boolean mouseScrolled(UiContext ctx, double mx, double my, double amount) {
        return false;
    }
}
