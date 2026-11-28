package client.sin30.gui.click;



import java.util.List;

/** A value group shown as a label with a gear; its children live in a popup, like Sin30's extras. */
final class UiGearRow extends UiRow {
    private final List<UiRow> children;
    private final UiMotion spin = new UiMotion(0.0f);

    UiGearRow(GroupValue group, List<UiRow> children) {
        super(group, group.getDisplayName());
        this.children = children;
    }

    @Override
    protected void draw(UiContext ctx, float x, float centerY, float w, float alpha) {
        float gx = right() - UiTheme.GEAR * 0.5f;
        drawLabel(ctx, x, centerY, gx - x - UiTheme.ROW_PAD - 12.0f, alpha);
        boolean open = ctx.gui.isPopupOpen(this);
        boolean hot = open || ctx.hovered(gx - 8, centerY - 8, 16, 16);
        float t = spin.toward(hot ? 1.0f : 0.0f, ctx.dt, 14.0f);
        int color = UiTheme.mix(UiTheme.ICON, UiTheme.ICON_HOVER, t);
        ctx.draw.icon(UiTheme.I_GEAR, gx, centerY, 10.5f, UiTheme.alpha(color, alpha));
    }

    @Override
    boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        if (button != 0 || !hit(mx, my)) return false;
        float gx = right() - UiTheme.GEAR;
        ctx.gui.togglePopup(this, () -> new UiRowsPopup(this, label, children), gx, centerY() - 6, UiTheme.GEAR, 12,
                true);
        return true;
    }

    @Override
    boolean matches(String query) {
        if (super.matches(query)) return true;
        for (UiRow child : children) if (child.matches(query)) return true;
        return false;
    }
}
