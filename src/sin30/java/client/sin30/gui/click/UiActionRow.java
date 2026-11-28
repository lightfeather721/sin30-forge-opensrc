package client.sin30.gui.click;

final class UiActionRow extends UiRow {
    private final ActionValue action;
    UiActionRow(ActionValue action) { super(action, action.getDisplayName()); this.action = action; }
    @Override protected void draw(UiContext ctx, float x, float centerY, float w, float alpha) {
        float buttonW = Math.min(100, w - UiTheme.ROW_PAD * 2);
        ctx.draw.rect(fieldX(buttonW), fieldY(), buttonW, UiTheme.FIELD_H, UiTheme.FIELD_RADIUS,
                UiTheme.alpha(hit(ctx.mouseX, ctx.mouseY) ? UiTheme.FIELD_HOVER : UiTheme.FIELD, alpha));
        ctx.draw.textCenter(label, right() - buttonW / 2, centerY, UiTheme.field(),
                UiTheme.alpha(UiTheme.LABEL, alpha));
    }
    @Override boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        if (button != 0 || !hit(mx, my)) return false;
        action.run();
        return true;
    }
}
