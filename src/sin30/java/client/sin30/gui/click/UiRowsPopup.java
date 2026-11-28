package client.sin30.gui.click;

import java.util.List;

/** The panel behind a gear icon: a titled stack of ordinary rows. */
final class UiRowsPopup extends UiPopup {
    private static final float TITLE_H = 20.0f;
    private final String title;
    private final List<UiRow> rows;

    UiRowsPopup(Object owner, String title, List<UiRow> rows) {
        super(owner);
        this.title = title;
        this.rows = rows;
        w = 206.0f;
        h = measure();
    }

    private float measure() {
        float height = TITLE_H + 4.0f;
        for (UiRow row : rows) height += row.targetHeight();
        return Math.max(TITLE_H + 12.0f, height);
    }

    @Override
    protected void layout(UiContext ctx) {
        h = measure();
    }

    @Override
    protected void draw(UiContext ctx, float alpha) {
        ctx.draw.textMid(title, x + 10.0f, y + TITLE_H * 0.5f + 1.0f, UiTheme.title(), UiTheme.alpha(UiTheme.TITLE, alpha));
        float rowY = y + TITLE_H;
        try (var clip = ctx.draw.clip(x, y, w, h)) {
            for (UiRow row : rows) {
                float height = row.height(ctx.dt);
                if (height <= 0.01f) continue;
                try (var rowClip = ctx.draw.clip(x, rowY, w, height)) {
                    row.render(ctx, x - 2.0f, rowY, w + 4.0f, alpha * row.visibility());
                }
                rowY += height;
            }
        }
    }

    @Override
    boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        for (UiRow row : rows) if (row.visible() && row.mouseClicked(ctx, mx, my, button)) return true;
        return true;
    }

    @Override
    void mouseDragged(UiContext ctx, double mx, double my) {
        for (UiRow row : rows) row.mouseDragged(ctx, mx, my);
    }

    @Override
    void mouseReleased() {
        for (UiRow row : rows) row.mouseReleased();
    }

    @Override
    boolean mouseScrolled(UiContext ctx, double mx, double my, double amount) {
        for (UiRow row : rows) if (row.mouseScrolled(ctx, mx, my, amount)) return true;
        return contains(mx, my);
    }
}
