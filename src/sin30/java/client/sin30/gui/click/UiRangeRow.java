package client.sin30.gui.click;



import java.util.Locale;

/** Range field: the accent band spans low..high; dragging moves whichever end is nearer. */
final class UiRangeRow extends UiRow {
    private final BoundsNumberValue bounds;
    private final UiMotion low;
    private final UiMotion high;
    private int dragging = -1;
    private double dragValue;

    UiRangeRow(BoundsNumberValue bounds) {
        super(bounds, bounds.getDisplayName());
        this.bounds = bounds;
        this.low = new UiMotion(fraction(bounds.getLow()));
        this.high = new UiMotion(fraction(bounds.getHigh()));
    }

    private float fraction(double value) {
        double span = bounds.getMax() - bounds.getMin();
        return span <= 0 ? 0.0f : (float) ((value - bounds.getMin()) / span);
    }

    @Override
    protected void draw(UiContext ctx, float x, float centerY, float w, float alpha) {
        float fw = UiTheme.FIELD_W, fh = UiTheme.SLIDER_H;
        float fx = fieldX(fw), fy = sliderY();
        drawLabel(ctx, x, centerY, fx - x - UiTheme.ROW_PAD - 6.0f, alpha);
        boolean hot = dragging >= 0 || ctx.hovered(fx, fieldY(), fw, UiTheme.FIELD_H);
        ctx.draw.rect(fx, fy, fw, fh, UiTheme.FIELD_RADIUS,
                UiTheme.alpha(hot ? UiTheme.FIELD_HOVER : UiTheme.FIELD, alpha));
        float a = low.toward(fraction(bounds.getLow()), ctx.dt, 24.0f);
        float b = high.toward(fraction(bounds.getHigh()), ctx.dt, 24.0f);
        float inset = UiSliderRow.FILL_INSET, innerW = fw - inset * 2.0f, innerH = fh - inset * 2.0f;
        float bandX = fx + inset + innerW * Math.min(a, b);
        float bandW = Math.max(innerH * 0.6f, innerW * Math.abs(b - a));
        bandW = Math.min(bandW, fx + fw - inset - bandX);
        ctx.draw.rect(bandX, fy + inset, bandW, innerH, UiTheme.FIELD_RADIUS - 0.5f, UiTheme.alpha(UiTheme.ACCENT, alpha));

        UiFont font = UiTheme.field();
        String text = format(bounds.getLow()) + " - " + format(bounds.getHigh());
        float textX = fx + (fw - font.width(text)) * 0.5f;
        int grey = UiTheme.alpha(hot ? UiTheme.FIELD_TEXT_HOVER : UiTheme.FIELD_TEXT, alpha);
        int white = UiTheme.alpha(0xFFFFFFFF, alpha);
        // Ranges are often narrow; only a band reaching the middle of the text turns it white.
        float center = textX + font.width(text) * 0.5f;
        float cover = Math.min(center - bandX, bandX + bandW - center);
        ctx.draw.textMid(text, textX, centerY, font, UiSliderRow.valueColor(cover, grey, white));
    }

    private String format(double value) {
        return switch (bounds.getRepresentation()) {
            case INT, MILLISECONDS -> String.valueOf(Math.round(value));
            case DOUBLE, DECIMAL -> String.format(Locale.ROOT, "%.2f", value);
        };
    }

    @Override
    boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        float fx = fieldX(UiTheme.FIELD_W);
        if (button != 0 || !shown || !UiContext.inside(mx, my, fx, fieldY(), UiTheme.FIELD_W, UiTheme.FIELD_H)) {
            return false;
        }
        double value = valueAt(mx);
        dragging = Math.abs(value - bounds.getLow()) <= Math.abs(value - bounds.getHigh()) ? 0 : 1;
        dragValue = dragging == 0 ? bounds.getLow() : bounds.getHigh();
        return true;
    }

    @Override
    void mouseDragged(UiContext ctx, double mx, double my) {
        if (dragging < 0 || !Double.isFinite(ctx.dragDeltaX) || ctx.dragDeltaX == 0) return;
        double min = bounds.getMin(), max = bounds.getMax();
        dragValue = Math.max(min, Math.min(max, dragValue + ctx.dragDeltaX
                * (bounds.getMax() - bounds.getMin()) / (UiTheme.FIELD_W - UiSliderRow.FILL_INSET * 2.0f)));
        double value = snap(dragValue);
        if (dragging == 0) bounds.setLow(value);
        else bounds.setHigh(value);
    }

    @Override
    void mouseReleased() {
        dragging = -1;
    }

    private double valueAt(double mx) {
        float inset = UiSliderRow.FILL_INSET;
        double t = Math.max(0.0, Math.min(1.0, (mx - fieldX(UiTheme.FIELD_W) - inset) / (UiTheme.FIELD_W - inset * 2.0f)));
        double raw = bounds.getMin() + t * (bounds.getMax() - bounds.getMin());
        return snap(raw);
    }

    private double snap(double raw) {
        double inc = bounds.getInc();
        double snapped = inc > 0 ? Math.round((raw - bounds.getMin()) / inc) * inc + bounds.getMin() : raw;
        return Math.max(bounds.getMin(), Math.min(bounds.getMax(), Math.round(snapped * 1e6) / 1e6));
    }

}
