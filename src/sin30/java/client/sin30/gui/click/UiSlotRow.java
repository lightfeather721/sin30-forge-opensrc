package client.sin30.gui.click;



/** Hotbar layout value: a summary field that opens the slot editor. */
final class UiSlotRow extends UiRow {
    private final SlotValue slots;

    UiSlotRow(SlotValue slots) {
        super(slots, slots.getDisplayName());
        this.slots = slots;
    }

    @Override
    protected void draw(UiContext ctx, float x, float centerY, float w, float alpha) {
        float fw = UiTheme.FIELD_W, fh = UiTheme.FIELD_H;
        float fx = fieldX(fw), fy = fieldY();
        drawLabel(ctx, x, centerY, fx - x - UiTheme.ROW_PAD - 6.0f, alpha);
        boolean open = ctx.gui.isPopupOpen(this);
        int count = slots.configuredSlots();
        UiComboRow.drawField(ctx, fx, fy, fw, fh, count == 0 ? "None" : count + (count == 1 ? " slot" : " slots"),
                open || ctx.hovered(fx, fy, fw, fh), alpha);
        ctx.draw.icon(open ? UiTheme.I_CHEVRON_UP : UiTheme.I_CHEVRON_DOWN, fx + fw - 8.0f, centerY, 9.0f,
                UiTheme.alpha(UiTheme.CHEVRON, alpha));
    }

    @Override
    boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        float fx = fieldX(UiTheme.FIELD_W), fy = fieldY();
        if (button != 0 || !shown || !UiContext.inside(mx, my, fx, fy, UiTheme.FIELD_W, UiTheme.FIELD_H)) return false;
        ctx.gui.togglePopup(this, () -> new UiSlotPopup(this, slots), fx, fy, UiTheme.FIELD_W, UiTheme.FIELD_H, false);
        return true;
    }
}
