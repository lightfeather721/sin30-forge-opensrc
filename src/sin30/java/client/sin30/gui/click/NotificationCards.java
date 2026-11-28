package client.sin30.gui.click;

import client.sin30.hud.HudLayout;
import client.sin30.hud.HudRenderer;
import client.sin30.manager.NotificationManager;
import client.sin30.render.Renderer;
import net.minecraft.client.gui.GuiGraphics;
import java.util.List;

/** The gameplay overlay and HUD editor share the ClickGUI's material, fonts and card drawing. */
public final class NotificationCards {
    static final float WIDTH = 196, HEIGHT = 40, GAP = 6;
    private NotificationCards() { }

    // Reserve the stack's footprint so incoming cards never move a saved HUD anchor.
    public static HudLayout.Size size() {
        return new HudLayout.Size(WIDTH, (HEIGHT + GAP) * NotificationManager.MAX_VISIBLE - GAP);
    }
    public static List<NotificationManager.Card> preview() {
        return List.of(
                new NotificationManager.Card("FullBright", "Module enabled", UiTheme.ACCENT,
                        NotificationManager.State.ENABLED, 1, .35f),
                new NotificationManager.Card("Freecam", "Module disabled", UiTheme.FIELD_TEXT_HOVER,
                        NotificationManager.State.DISABLED, 1, .65f),
                new NotificationManager.Card("hud", "Module enabled", UiTheme.ACCENT,
                        NotificationManager.State.ENABLED, 1, .9f));
    }
    public static void render(GuiGraphics graphics, HudRenderer.Widget widget) {
        if (widget.cards().stream().noneMatch(c -> c.visibility() > .001f)) return;
        Renderer.render(graphics, canvas -> {
            CanvasUiDraw draw = new CanvasUiDraw();
            draw.begin(canvas, graphics, false);
            draw.preparePanels();
            draw(draw, widget);
        });
    }
    static void draw(UiDraw draw, HudRenderer.Widget widget) {
        var bounds = widget.bounds();
        try (var scope = draw.push()) {
            draw.translate(bounds.x(), bounds.y());
            draw.scale(bounds.scale());
            float offset = 0;
            try (var clip = draw.clip(0, 0, widget.size().width(), widget.size().height())) {
                // Newest card sits at the bottom. Its entrance gently lifts the older cards.
                for (int i = widget.cards().size() - 1; i >= 0; i--) {
                    var card = widget.cards().get(i);
                    float visibility = Math.max(0, Math.min(1, card.visibility()));
                    if (visibility > .001f) {
                        float y = Math.max(0, widget.size().height() - HEIGHT - offset - (1 - visibility) * 8);
                        try (var cardScope = draw.push()) {
                            draw.translate(0, y);
                            draw.opacity(visibility);
                            card(draw, card);
                        }
                    }
                    offset += (HEIGHT + GAP) * visibility;
                }
            }
        }
    }
    private static void card(UiDraw draw, NotificationManager.Card card) {
        boolean enabled = card.state() == NotificationManager.State.ENABLED;
        boolean info = card.state() == NotificationManager.State.INFO;
        int accent = info ? card.color() : enabled ? UiTheme.ACCENT : UiTheme.FIELD_TEXT_HOVER;
        draw.panel(0, 0, WIDTH, HEIGHT, UiTheme.RADIUS, UiTheme.WINDOW, 1);
        draw.outline(.5f, .5f, WIDTH - 1, HEIGHT - 1, UiTheme.RADIUS, .5f,
                UiTheme.alpha(UiTheme.GROUP_BORDER, .6f));
        draw.rect(0, 8, 2, 24, 1, accent);
        draw.rect(11, 8, 22, 22, 4, UiTheme.alpha(accent, .10f));
        draw.icon(info ? UiTheme.I_INFO : enabled ? UiTheme.I_CHECK : UiTheme.I_CLOSE, 22, 19, 11, accent);
        draw.textMid(UiTheme.fit(card.title(), UiTheme.label(), WIDTH - 78), 42, 13,
                UiTheme.label(), UiTheme.LABEL);
        draw.textMid(UiTheme.fit(card.message(), UiTheme.small(), WIDTH - 54), 42, 26,
                UiTheme.small(), UiTheme.FIELD_TEXT_HOVER);
        draw.textRightMid(info ? "INFO" : enabled ? "ON" : "OFF", WIDTH - 12, 13, UiTheme.small(), accent);
        draw.rect(11, HEIGHT - 5, WIDTH - 22, 1, .5f, UiTheme.GROUP_BORDER);
        draw.rect(11, HEIGHT - 5, (WIDTH - 22) * Math.max(0, Math.min(1, card.remaining())), 1, .5f,
                UiTheme.alpha(accent, .8f));
    }
}
