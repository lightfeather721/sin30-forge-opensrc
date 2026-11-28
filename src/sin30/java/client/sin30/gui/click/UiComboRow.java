package client.sin30.gui.click;






import java.util.ArrayList;
import java.util.List;

/** Dropdown field: dim value text and a chevron; opens a list popup underneath. */
final class UiComboRow extends UiRow {
    private final UiListPopup.Model model;
    private final java.util.function.Supplier<String> summary;
    private final UiMotion chevron = new UiMotion(0.0f);

    private UiComboRow(Value<?> value, UiListPopup.Model model, java.util.function.Supplier<String> summary) {
        super(value, value.getDisplayName());
        this.model = model;
        this.summary = summary;
    }

    static UiComboRow single(ModeValue mode) {
        UiListPopup.Model model = new UiListPopup.Model() {
            private String[] modes() {
                String[] modes = mode.getAvailableModes();
                return modes == null ? new String[0] : modes;
            }

            @Override public int size() { return modes().length; }
            @Override public String label(int index) { return ClickGuiLanguage.mode(modes()[index]); }
            @Override public boolean selected(int index) {
                return modes()[index].equalsIgnoreCase(mode.getAvailableModeName());
            }
            @Override public void click(int index) { mode.setMode(modes()[index]); }
            @Override public boolean multi() { return false; }
        };
        return new UiComboRow(mode, model, () -> ClickGuiLanguage.mode(mode.getAvailableModeName()));
    }

    static UiComboRow multi(MultiBoolValue multi) {
        UiListPopup.Model model = new UiListPopup.Model() {
            private List<BoolValue> options() {
                List<BoolValue> available = new ArrayList<>();
                for (BoolValue option : multi.options) if (option.isAvailable()) available.add(option);
                return available;
            }

            @Override public int size() { return options().size(); }
            @Override public String label(int index) { return ClickGuiLanguage.text(options().get(index).getDisplayName()); }
            @Override public boolean selected(int index) { return Boolean.TRUE.equals(options().get(index).getValue()); }
            @Override public void click(int index) {
                BoolValue option = options().get(index);
                multi.set(option.getName(), !Boolean.TRUE.equals(option.getValue()));
            }
            @Override public boolean multi() { return true; }
        };
        return new UiComboRow(multi, model, () -> {
            StringBuilder text = new StringBuilder();
            for (BoolValue option : multi.options) {
                if (!option.isAvailable() || !Boolean.TRUE.equals(option.getValue())) continue;
                if (!text.isEmpty()) text.append(", ");
                text.append(ClickGuiLanguage.text(option.getDisplayName()));
            }
            return text.isEmpty() ? ClickGuiLanguage.text("None") : text.toString();
        });
    }

    @Override
    protected void draw(UiContext ctx, float x, float centerY, float w, float alpha) {
        float fw = UiTheme.FIELD_W, fh = UiTheme.FIELD_H;
        float fx = fieldX(fw), fy = fieldY();
        drawLabel(ctx, x, centerY, fx - x - UiTheme.ROW_PAD - 6.0f, alpha);
        boolean open = ctx.gui.isPopupOpen(this);
        boolean hot = open || ctx.hovered(fx, fy, fw, fh);
        drawField(ctx, fx, fy, fw, fh, summary.get(), hot, alpha);
        float turn = chevron.toward(open ? 1.0f : 0.0f, ctx.dt, 18.0f);
        ctx.draw.icon(turn > 0.5f ? UiTheme.I_CHEVRON_UP : UiTheme.I_CHEVRON_DOWN, fx + fw - 9.0f, centerY,
                9.5f, UiTheme.alpha(UiTheme.CHEVRON, alpha));
    }

    static void drawField(UiContext ctx, float fx, float fy, float fw, float fh, String text, boolean hot,
                          float alpha) {
        ctx.draw.rect(fx, fy, fw, fh, UiTheme.FIELD_RADIUS, UiTheme.alpha(hot ? UiTheme.FIELD_HOVER : UiTheme.FIELD, alpha));
        UiFont font = UiTheme.field();
        String shown = UiTheme.fit(text, font, fw - 24.0f);
        ctx.draw.textMid(shown, fx + 7.0f, fy + fh * 0.5f, font,
                UiTheme.alpha(hot ? UiTheme.FIELD_TEXT_HOVER : UiTheme.FIELD_TEXT, alpha));
    }

    @Override
    boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        float fx = fieldX(UiTheme.FIELD_W), fy = fieldY();
        if (button != 0 || !shown || !UiContext.inside(mx, my, fx, fy, UiTheme.FIELD_W, UiTheme.FIELD_H)) {
            return false;
        }
        ctx.gui.togglePopup(this, () -> new UiListPopup(this, model, UiTheme.FIELD_W), fx, fy, UiTheme.FIELD_W,
                UiTheme.FIELD_H, false);
        return true;
    }

    @Override
    boolean matches(String query) {
        if (super.matches(query)) return true;
        for (int i = 0; i < model.size(); i++) if (model.label(i).toLowerCase().contains(query)) return true;
        return false;
    }
}
