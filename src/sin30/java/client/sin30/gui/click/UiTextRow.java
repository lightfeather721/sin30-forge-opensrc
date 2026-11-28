package client.sin30.gui.click;



/** Text value in a dark field; click to edit in place, Enter keeps it, Escape restores it. */
final class UiTextRow extends UiRow implements UiKeySink {
    private final TextValue text;
    private final UiTextInput input = new UiTextInput(128);
    private boolean editing;
    private String before = "";
    private Sin30ClickGui editingGui;

    UiTextRow(TextValue text) {
        super(text, text.getDisplayName());
        this.text = text;
        input.onChange(text::setValue)
                .onSubmit(value -> stop(null))
                .onCancel(() -> {
                    text.setValue(before);
                    stop(null);
                });
    }

    @Override
    protected void draw(UiContext ctx, float x, float centerY, float w, float alpha) {
        float fw = UiTheme.FIELD_W, fh = UiTheme.FIELD_H;
        float fx = fieldX(fw), fy = fieldY();
        drawLabel(ctx, x, centerY, fx - x - UiTheme.ROW_PAD - 6.0f, alpha);
        boolean hot = editing || ctx.hovered(fx, fy, fw, fh);
        ctx.draw.rect(fx, fy, fw, fh, UiTheme.FIELD_RADIUS, UiTheme.alpha(hot ? UiTheme.FIELD_HOVER : UiTheme.FIELD, alpha));
        UiFont font = UiTheme.field();
        if (editing) {
            input.render(ctx.draw, fx + 6.0f, centerY, fw - 12.0f, font, UiTheme.alpha(UiTheme.LABEL, alpha), true, "", 0);
            ctx.draw.outline(fx, fy, fw, fh, UiTheme.FIELD_RADIUS, 0.5f, UiTheme.alpha(UiTheme.ACCENT_DIM, alpha));
        } else {
            String value = text.getValue() == null || text.getValue().isEmpty() ? "Empty" : text.getValue();
            String shown = UiTheme.fit(value, font, fw - 12.0f);
            ctx.draw.textCenter(shown, fx + fw * 0.5f, centerY, font,
                    UiTheme.alpha(hot ? UiTheme.FIELD_TEXT_HOVER : UiTheme.FIELD_TEXT, alpha));
        }
    }

    @Override
    boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        float fx = fieldX(UiTheme.FIELD_W);
        if (button != 0 || !shown || !UiContext.inside(mx, my, fx, fieldY(), UiTheme.FIELD_W, UiTheme.FIELD_H)) {
            return false;
        }
        if (!editing) {
            before = text.getValue() == null ? "" : text.getValue();
            input.set(before);
            input.focused();
            editing = true;
            editingGui = ctx.gui;
            ctx.gui.focus(this);
        }
        return true;
    }

    private void stop(UiContext ignored) {
        editing = false;
        Sin30ClickGui gui = editingGui;
        editingGui = null;
        if (gui != null) gui.focus(null);
    }

    @Override
    public boolean keyPressed(int key, int modifiers) {
        if (!editing) return false;
        input.keyPressed(key, modifiers);
        return true;
    }

    @Override
    public boolean charTyped(char character) {
        return editing && input.charTyped(character);
    }

    @Override
    public void focusLost() {
        editing = false;
        editingGui = null;
    }

    boolean editing() {
        return editing;
    }
}
