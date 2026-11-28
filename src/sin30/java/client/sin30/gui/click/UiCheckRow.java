package client.sin30.gui.click;



import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Label with a small box on the right, filled with the slider accent when enabled. */
class UiCheckRow extends UiRow {
    private final BooleanSupplier getter;
    private final Consumer<Boolean> setter;
    private final UiMotion check;

    UiCheckRow(Value<?> value, String label, BooleanSupplier getter, Consumer<Boolean> setter) {
        super(value, label);
        this.getter = getter;
        this.setter = setter;
        this.check = new UiMotion(getter.getAsBoolean() ? 1.0f : 0.0f);
    }

    @Override
    protected void draw(UiContext ctx, float x, float centerY, float w, float alpha) {
        float t = check.toward(getter.getAsBoolean() ? 1.0f : 0.0f, ctx.dt, 22.0f);
        float size = UiTheme.CHECK;
        float boxX = right() - size;
        float used = accessory(ctx, boxX - 6.0f, centerY, alpha);
        drawLabel(ctx, x, centerY, boxX - used - x - UiTheme.ROW_PAD - 6.0f, alpha);
        int box = UiTheme.mix(UiTheme.FIELD, UiTheme.FIELD_HOVER, hover.value());
        box = UiTheme.mix(box, UiTheme.ACCENT, t);
        ctx.draw.rect(boxX, centerY - size * 0.5f, size, size, 2.0f, UiTheme.alpha(box, alpha));
    }

    /** Something drawn left of the box, ending at {@code right}; returns the width it took. */
    protected float accessory(UiContext ctx, float right, float centerY, float alpha) {
        return 0.0f;
    }

    @Override
    boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        if (button != 0 || !hit(mx, my)) return false;
        setter.accept(!getter.getAsBoolean());
        return true;
    }
}
