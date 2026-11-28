package client.sin30.gui.click;



import java.util.Locale;

/** A small color chip on the right; clicking it opens the picker beneath. */
final class UiColorRow extends UiRow {
    private final ColorValue color;

    UiColorRow(ColorValue color) {
        super(color, color.getDisplayName());
        this.color = color;
    }

    private float chipX() {
        return right() - UiTheme.CHIP_W;
    }

    @Override
    protected void draw(UiContext ctx, float x, float centerY, float w, float alpha) {
        float cx = chipX(), cy = centerY - UiTheme.CHIP_H * 0.5f;
        drawLabel(ctx, x, centerY, cx - x - UiTheme.ROW_PAD - 6.0f, alpha);
        int argb = color.getColor();
        if ((argb >>> 24) < 255) {
            ctx.draw.rect(cx, cy, UiTheme.CHIP_W, UiTheme.CHIP_H, 2.0f, UiTheme.alpha(0xFF5A5A5A, alpha));
            ctx.draw.rect(cx, cy, UiTheme.CHIP_W * 0.5f, UiTheme.CHIP_H * 0.5f, 0.0f, UiTheme.alpha(0xFF3A3A3A, alpha));
            ctx.draw.rect(cx + UiTheme.CHIP_W * 0.5f, cy + UiTheme.CHIP_H * 0.5f, UiTheme.CHIP_W * 0.5f,
                    UiTheme.CHIP_H * 0.5f, 0.0f, UiTheme.alpha(0xFF3A3A3A, alpha));
        }
        ctx.draw.rect(cx, cy, UiTheme.CHIP_W, UiTheme.CHIP_H, 2.0f, UiTheme.alpha(argb, alpha));
        if (ctx.gui.isPopupOpen(this) || ctx.hovered(cx - 2, cy - 2, UiTheme.CHIP_W + 4, UiTheme.CHIP_H + 4)) {
            ctx.draw.outline(cx - 1.0f, cy - 1.0f, UiTheme.CHIP_W + 2.0f, UiTheme.CHIP_H + 2.0f, 2.5f, 0.6f,
                    UiTheme.alpha(0x66FFFFFF, alpha));
        }
    }

    @Override
    boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        float cx = chipX(), cy = centerY() - UiTheme.CHIP_H * 0.5f;
        if (button != 0 || !shown || !UiContext.inside(mx, my, cx - 3, cy - 4, UiTheme.CHIP_W + 6, UiTheme.CHIP_H + 8)) {
            return false;
        }
        ctx.gui.togglePopup(this, () -> new UiColorPopup(this, color, ctx.gui), cx - 12.0f, cy,
                UiTheme.CHIP_W, UiTheme.CHIP_H, false);
        return true;
    }

    @Override
    boolean matches(String query) {
        return super.matches(query) || UiColorPopup.hexString(color.getRawColor()).toLowerCase(Locale.ROOT).contains(query);
    }
}
