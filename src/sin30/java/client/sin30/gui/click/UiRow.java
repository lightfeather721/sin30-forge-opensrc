package client.sin30.gui.click;




import java.util.Locale;

/**
 * One line of a group box: a label on the left and its control on the right. Rows remember
 * where they were drawn last frame so input between frames hits exactly what is on screen.
 */
abstract class UiRow {
    protected final Value<?> value;
    protected final String label;
    private final UiMotion visibility;
    protected final UiMotion hover = new UiMotion(0.0f);
    protected float x, y, w;
    protected boolean shown;

    protected UiRow(Value<?> value, String label) {
        this.value = value;
        this.label = label;
        this.visibility = new UiMotion(visible() ? 1.0f : 0.0f);
    }

    boolean visible() {
        return value == null || value.isAvailable();
    }

    /** Settled height, used for column balancing. */
    float targetHeight() {
        return visible() ? UiTheme.ROW_H : 0.0f;
    }

    /** Animated height, used for drawing. */
    float height(float dt) {
        return visibility.toward(visible() ? 1.0f : 0.0f, dt, 18.0f) * UiTheme.ROW_H;
    }

    float visibility() {
        return visibility.value();
    }

    final void render(UiContext ctx, float x, float y, float w, float alpha) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.shown = alpha > 0.5f && visibility.value() > 0.9f;
        boolean hovered = ctx.hovered(x, y, w, UiTheme.ROW_H);
        hover.toward(hovered ? 1.0f : 0.0f, ctx.dt, 16.0f);
        draw(ctx, x, y + UiTheme.ROW_H * 0.5f, w, alpha);
    }

    /** Draws the row; {@code centerY} is the row's vertical middle. */
    protected abstract void draw(UiContext ctx, float x, float centerY, float w, float alpha);

    protected void drawLabel(UiContext ctx, float x, float centerY, float maxWidth, float alpha) {
        UiFont font = UiTheme.label();
        int color = privileged() ? UiTheme.ORANGE : UiTheme.mix(UiTheme.LABEL, UiTheme.LABEL_HOVER, hover.value());
        ctx.draw.textMid(UiTheme.fit(ClickGuiLanguage.text(label), font, maxWidth), x + UiTheme.ROW_PAD, centerY, font,
                UiTheme.alpha(color, alpha));
    }

    /** Sin30 marks risky features orange; here that is anything outside the default user group. */
    protected boolean privileged() {
        return value != null && value.getGroup() != Group.User;
    }

    protected float right() {
        return x + w - UiTheme.ROW_PAD;
    }

    protected float centerY() {
        return y + UiTheme.ROW_H * 0.5f;
    }

    protected boolean hit(double mx, double my) {
        return shown && UiContext.inside(mx, my, x, y, w, UiTheme.ROW_H);
    }

    boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        return false;
    }

    void mouseDragged(UiContext ctx, double mx, double my) {
    }

    void mouseReleased() {
    }

    boolean mouseScrolled(UiContext ctx, double mx, double my, double amount) {
        return false;
    }

    boolean matches(String query) {
        return label.toLowerCase(Locale.ROOT).contains(query)
                || ClickGuiLanguage.text(label).toLowerCase(Locale.ROOT).contains(query);
    }

    /** Field geometry shared by controls that sit in a dark field on the right. */
    protected float fieldX(float width) {
        return right() - width;
    }

    protected float fieldY() {
        return centerY() - UiTheme.FIELD_H * 0.5f;
    }

    /** Sliders are a slimmer track than dropdown fields but keep the full field as hit area. */
    protected float sliderY() {
        return centerY() - UiTheme.SLIDER_H * 0.5f;
    }

    protected static String formatNumber(double value, double increment) {
        if (increment >= 1.0 && value == Math.rint(value)) return String.valueOf((long) value);
        String text = String.format(Locale.ROOT, "%.2f", value);
        return text.replaceAll("0+$", "").replaceAll("\\.$", "");
    }
}
