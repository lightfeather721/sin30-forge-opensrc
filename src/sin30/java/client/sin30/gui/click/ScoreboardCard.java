package client.sin30.gui.click;

import client.sin30.hud.HudLayout;
import client.sin30.hud.HudRenderer;
import client.sin30.hud.ScoreboardView;
import client.sin30.modules.impl.render.ScoreBoard;
import client.sin30.render.Renderer;
import net.minecraft.client.gui.GuiGraphics;

/** Uses the exact same Google Sans font and corrected text position as ClickGUI. */
public final class ScoreboardCard {
    private ScoreboardCard() { }
    private static UiFont font(ScoreboardView.TextStyle style) {
        int flags = (style.bold() ? java.awt.Font.BOLD : 0) | (style.italic() ? java.awt.Font.ITALIC : 0);
        return UiTheme.fonts.scoreboard(flags);
    }
    public static ScoreboardView.Board board(boolean preview) {
        var objective = ScoreBoard.objective();
        return objective == null && preview ? ScoreboardView.preview() : ScoreboardView.snapshot(objective,
                ScoreBoard.INSTANCE != null && ScoreBoard.INSTANCE.replace.getValue());
    }
    static ScoreboardView.Layout layout(ScoreboardView.Board board) {
        return ScoreboardView.layout(board, run -> font(run.style()).width(run.text()), UiTheme.title().height());
    }
    public static HudLayout.Size size() {
        var layout = layout(board(true));
        return new HudLayout.Size(layout.width(), layout.height());
    }
    public static void render(GuiGraphics graphics, HudRenderer.Widget widget) {
        if (!ScoreBoard.visible()) return;
        Renderer.render(graphics, canvas -> {
            var draw = new CanvasUiDraw(); draw.begin(canvas, graphics, false); draw.preparePanels();
            draw(draw, widget, board(false));
        });
    }
    static void draw(UiDraw draw, HudRenderer.Widget widget, ScoreboardView.Board board) {
        if (board.title().isEmpty() && board.rows().isEmpty()) return;
        var layout = layout(board);
        var bounds = widget.bounds();
        try (var scope = draw.push()) {
            draw.translate(bounds.x(), bounds.y()); draw.scale(bounds.scale());
            draw.panel(0, 0, layout.width(), layout.height(), 5, 0xA018181C, 1);
            for (var placed : layout.text()) {
                var run = placed.run(); var style = run.style(); var font = font(style);
                draw.text(run.text(), placed.x(), placed.y(), font, style.color());
                if (style.underline()) draw.rect(placed.x(), placed.y() + layout.lineHeight() - 1, placed.width(), .6f, style.color());
                if (style.strike()) draw.rect(placed.x(), placed.y() + layout.lineHeight() * .5f, placed.width(), .6f, style.color());
            }
        }
    }
}
