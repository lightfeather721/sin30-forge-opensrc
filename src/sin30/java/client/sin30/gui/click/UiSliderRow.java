package client.sin30.gui.click;

import org.lwjgl.glfw.GLFW;

import java.math.BigDecimal;

/**
 * Number field with an accent fill from the left and the value centered on top; the value turns
 * white once the fill reaches it. Drag to set, scroll to step, right-click to type a value.
 */
final class UiSliderRow extends UiRow implements UiKeySink {
    static final float FILL_INSET = 1.5f;

    private final NumberValue number;
    private final UiMotion fill;
    private final UiTextInput entry = new UiTextInput(24);
    private Sin30ClickGui gui;
    private boolean dragging;
    private double dragValue;
    private boolean editing;

    UiSliderRow(NumberValue number) {
        super(number, number.getDisplayName());
        this.number = number;
        this.fill = new UiMotion(fraction());
        entry.onSubmit(this::applyEntry).onCancel(() -> editing = false);
    }

    private float fraction() {
        double min = number.getMin(), max = number.getMax();
        return max <= min ? 0.0f : (float) ((number.getValue() - min) / (max - min));
    }

    @Override
    protected void draw(UiContext ctx, float x, float centerY, float w, float alpha) {
        float fw = UiTheme.FIELD_W, fh = editing ? UiTheme.FIELD_H : UiTheme.SLIDER_H;
        float fx = fieldX(fw), fy = editing ? fieldY() : sliderY();
        drawLabel(ctx, x, centerY, fx - x - UiTheme.ROW_PAD - 6.0f, alpha);
        boolean hot = editing || dragging || ctx.hovered(fx, fieldY(), fw, UiTheme.FIELD_H);
        ctx.draw.rect(fx, fy, fw, fh, UiTheme.FIELD_RADIUS,
                UiTheme.alpha(hot ? UiTheme.FIELD_HOVER : UiTheme.FIELD, alpha));
        UiFont font = UiTheme.field();
        if (editing) {
            entry.render(ctx.draw, fx + 6.0f, centerY, fw - 12.0f, font, UiTheme.alpha(UiTheme.LABEL, alpha),
                    true, "", 0);
            ctx.draw.outline(fx, fy, fw, fh, UiTheme.FIELD_RADIUS, 0.5f, UiTheme.alpha(UiTheme.ACCENT_DIM, alpha));
            return;
        }
        float t = Math.max(0.0f, Math.min(1.0f, fill.toward(fraction(), ctx.dt, dragging ? 40.0f : 18.0f)));
        // The fill sits inset in the track, like a bar inside a groove.
        float inset = FILL_INSET, innerW = fw - inset * 2.0f, innerH = fh - inset * 2.0f;
        float fillW = innerW * t;
        if (fillW > 0.25f) {
            ctx.draw.rect(fx + inset, fy + inset, Math.max(fillW, Math.min(innerW, innerH * 0.6f)), innerH,
                    UiTheme.FIELD_RADIUS - 0.5f, UiTheme.alpha(UiTheme.ACCENT, alpha));
        }
        String text = formatNumber(number.getValue(), number.getInc());
        float textX = fx + (fw - font.width(text)) * 0.5f;
        int grey = UiTheme.alpha(hot ? UiTheme.FIELD_TEXT_HOVER : UiTheme.FIELD_TEXT, alpha);
        int color = valueColor(fx + inset + fillW - textX, grey, UiTheme.alpha(0xFFFFFFFF, alpha));
        ctx.draw.textMid(text, textX, centerY, font, color);
    }

    /**
     * Grey while the text sits on the empty track, white as soon as the fill reaches under it.
     * One color for the whole value reads better than a glyph split between two; {@code cover}
     * is how far the fill reaches into the text, eased over a few units.
     */
    static int valueColor(float cover, int grey, int white) {
        return UiTheme.mix(grey, white, cover / 4.0f);
    }

    @Override
    boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        float fx = fieldX(UiTheme.FIELD_W), fy = fieldY();
        if (!shown || !UiContext.inside(mx, my, fx, fy, UiTheme.FIELD_W, UiTheme.FIELD_H)) return false;
        if (button == 1) {
            gui = ctx.gui;
            gui.focus(this);
            dragging = false;
            editing = true;
            entry.set(BigDecimal.valueOf(number.getValue()).stripTrailingZeros().toPlainString());
            entry.selectAll();
            entry.focused();
            return true;
        }
        if (button != 0) return false;
        if (editing) return true;
        dragging = true;
        dragValue = number.getValue();
        return true;
    }

    @Override
    void mouseDragged(UiContext ctx, double mx, double my) {
        if (dragging && Double.isFinite(ctx.dragDeltaX) && ctx.dragDeltaX != 0) {
            dragValue = Math.max(number.getMin(), Math.min(number.getMax(), dragValue
                    + ctx.dragDeltaX * (number.getMax() - number.getMin())
                    / (UiTheme.FIELD_W - FILL_INSET * 2.0f)));
            set(dragValue);
        }
    }

    @Override
    void mouseReleased() {
        dragging = false;
    }

    @Override
    boolean mouseScrolled(UiContext ctx, double mx, double my, double amount) {
        if (!shown || !UiContext.inside(mx, my, fieldX(UiTheme.FIELD_W), fieldY(), UiTheme.FIELD_W, UiTheme.FIELD_H)) {
            return false;
        }
        if (editing) return true;
        double step = number.getInc() > 0 ? number.getInc() : (number.getMax() - number.getMin()) / 100.0;
        set(number.getValue() + Math.signum(amount) * step);
        return true;
    }

    private void set(double raw) {
        if (!Double.isFinite(raw)) return;
        double min = number.getMin(), max = number.getMax(), inc = number.getInc();
        raw = Math.max(min, Math.min(max, raw));
        double snapped = inc > 0 ? Math.round((raw - min) / inc) * inc + min : raw;
        // Rounding the step keeps 0.1-increments from drifting into 0.30000000000000004.
        snapped = Math.round(snapped * 1e6) / 1e6;
        number.setValue(Math.max(min, Math.min(max, snapped)));
    }

    private void applyEntry(String text) {
        try {
            set(Double.parseDouble(text.trim().replace(',', '.')));
        } catch (NumberFormatException ignored) {
        }
        editing = false;
    }

    @Override
    public boolean keyPressed(int key, int modifiers) {
        if (!editing) return false;
        if (key == GLFW.GLFW_KEY_TAB) applyEntry(entry.text());
        else entry.keyPressed(key, modifiers);
        if (!editing) gui.focus(null);
        return true;
    }

    @Override
    public boolean charTyped(char character) {
        if (!editing) return false;
        if (Character.isDigit(character) || character == '.' || character == '-' || character == ',') {
            entry.charTyped(character);
        }
        return true;
    }

    @Override
    public void focusLost() {
        if (editing) applyEntry(entry.text());
    }

    boolean editing() {
        return editing;
    }
}
