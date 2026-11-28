package client.sin30.gui.click;

import client.sin30.Sin30Client;
import client.sin30.hud.HudLayout;
import client.sin30.hud.HudRenderer;
import client.sin30.manager.PlaytimeTracker;
import client.sin30.render.Renderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Account playtime in the same frosted material and Google Sans as the other HUD cards. */
public final class PlaytimeCard {
    private static final float WIDTH = 148, HEIGHT = 40;
    private PlaytimeCard() { }
    public static HudLayout.Size size() { return new HudLayout.Size(WIDTH, HEIGHT); }
    public static String time(boolean preview) {
        var tracker = Sin30Client.instance == null ? null : Sin30Client.instance.getPlaytimeTracker();
        return PlaytimeTracker.formatDuration(preview ? 754_000L : tracker == null ? 0 : tracker.currentMillis());
    }
    public static void render(GuiGraphics graphics, HudRenderer.Widget widget) {
        var mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null || mc.options.renderDebug) return;
        String time = time(false);
        Renderer.render(graphics, canvas -> {
            var draw = new CanvasUiDraw(); draw.begin(canvas, graphics, false); draw.preparePanels();
            draw(draw, widget, time);
        });
    }
    static void draw(UiDraw draw, HudRenderer.Widget widget, String time) {
        var bounds = widget.bounds();
        try (var scope = draw.push()) {
            draw.translate(bounds.x(), bounds.y()); draw.scale(bounds.scale());
            draw.panel(0, 0, WIDTH, HEIGHT, UiTheme.RADIUS, UiTheme.WINDOW, 1);
            draw.outline(.5f, .5f, WIDTH - 1, HEIGHT - 1, UiTheme.RADIUS, .5f,
                    UiTheme.alpha(UiTheme.GROUP_BORDER, .6f));
            draw.rect(0, 8, 2, 24, 1, UiTheme.ACCENT);
            draw.rect(10, 9, 22, 22, 4, UiTheme.alpha(UiTheme.ACCENT, .10f));
            draw.outline(14, 13, 14, 14, 7, .9f, UiTheme.ACCENT);
            draw.rect(20.5f, 16, 1, 4.5f, .5f, UiTheme.ACCENT);
            draw.rect(21, 20, 4, 1, .5f, UiTheme.ACCENT);
            draw.textMid("Playtime", 42, 12, UiTheme.small(), UiTheme.FIELD_TEXT_HOVER);
            draw.textMid(time, 42, 26, UiTheme.title(), UiTheme.TITLE);
        }
    }
}
