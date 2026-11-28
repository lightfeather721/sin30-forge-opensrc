package client.sin30.modules.impl.render;

import client.sin30.Sin30Client;
import client.sin30.gui.click.HudEditorScreen;
import client.sin30.gui.click.Sin30ClickGui;
import client.sin30.hud.HudLayout;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.ActionSetting;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.MultiSelectSetting;
import client.sin30.settings.impl.NumberSetting;

/** Global switch for client HUD widgets; removing a widget preserves it in the Add HUD catalog. */
public final class Hud extends Module {
    /**
     * Every HUD card captures and blurs the whole scene once per frame, which is the single most
     * expensive thing the in-game HUD does.  Turning it off swaps the frosted panels for flat
     * rounded rectangles and unlocks the opacity slider below.
     */
    public final BooleanSetting blur = new BooleanSetting("Blur", true);
    public final NumberSetting opacity = new NumberSetting("Opacity", 100, 0, 100, 1, () -> !this.blur.getValue());
    public final ActionSetting editHud = new ActionSetting("Edit HUD", this::openEditor);
    public final MultiSelectSetting mapTargets = new MultiSelectSetting(
            "Map Targets", "Players", "Teammates", "Monsters", "Animals", "Slimes")
            .withDefaults("Players", "Teammates", "Monsters");
    private final HudLayout layout = new HudLayout();

    public Hud() { super("hud", Category.RENDER); }
    public HudLayout layout() { return layout; }
    public static Hud active() {
        return Sin30Client.instance == null ? null : Sin30Client.instance.getModuleManager().getModule(Hud.class);
    }
    public void openEditor() {
        openEditor(null);
    }
    public void openEditor(HudLayout.Type focus) {
        if (mc == null) return;
        if (focus != null) layout.show(focus);
        if (mc.screen instanceof Sin30ClickGui gui) gui.saveLayout();
        mc.setScreen(new HudEditorScreen(mc.screen, this, focus));
    }
}
