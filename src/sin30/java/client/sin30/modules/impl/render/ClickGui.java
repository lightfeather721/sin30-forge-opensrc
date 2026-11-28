package client.sin30.modules.impl.render;

import client.sin30.ClientBase;
import client.sin30.Sin30Client;
import client.sin30.gui.click.Sin30ClickGui;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.settings.impl.GroupSetting;
import client.sin30.settings.impl.ActionSetting;
import com.google.gson.JsonObject;

/** The clickgui toggle and its RShift binding. */
public final class ClickGui extends Module {
    public static final int OPEN_KEY = 344;
    public static ClickGui INSTANCE;

    /** Display language for ClickGUI; underlying module and setting keys stay unchanged. */
    public final ModeSetting language = new ModeSetting("Language", "English", "中文").withDefault("English");
    public final ModeSetting mode = new ModeSetting("Mode", "Flat", "Third Person").withDefault("Flat");
    // Panel-GUI's third-person defaults, exposed through the existing ClickGUI controls.
    public final NumberSetting screenDistance = number("Screen Distance", 2.5, .5, 10, .05);
    public final NumberSetting screenYaw = number("Screen Yaw", 160, -360, 360, 1);
    public final NumberSetting screenPitch = number("Screen Pitch", 0, -85, 85, 1);
    public final NumberSetting screenScale = number("Screen Scale", 3.5, .5, 10, .05);
    public final NumberSetting cameraDistance = number("Camera Distance", 1.7, .5, 6, .05);
    public final NumberSetting cameraSide = number("Camera Side", -1.2, -4, 4, .05);
    public final NumberSetting cameraHeight = number("Camera Height", 1.5, -1, 4, .05);
    public final NumberSetting cameraPitch = number("Camera Pitch", 10, -80, 80, 1);
    public final BooleanSetting parallax = new BooleanSetting("Mouse Parallax", true);
    public final NumberSetting mouseYaw = number("Mouse Yaw", .1, 0, 1, .01);
    public final NumberSetting mousePitch = number("Mouse Pitch", .03, 0, 1, .01);
    public final BooleanSetting mirror = new BooleanSetting("Mirror", false);
    public final BooleanSetting blockedFallback = new BooleanSetting("Blocked First Person", false);
    public final NumberSetting avatarYaw = number("Avatar Yaw", 30, -180, 180, 1);
    public final NumberSetting avatarBody = number("Avatar Body", 20, -180, 180, 1);
    public final NumberSetting transition = number("Transition ms", 300, 0, 2000, 10);
    public final BooleanSetting autoFov = new BooleanSetting("Auto FOV Scale", true);
    public final GroupSetting panelScreen = new GroupSetting("3D Screen", screenDistance,
            screenYaw, screenPitch, screenScale);
    public final GroupSetting panelCamera = new GroupSetting("3D Camera", cameraDistance, cameraSide,
            cameraHeight, cameraPitch, parallax, mouseYaw, mousePitch, mirror, blockedFallback,
            avatarYaw, avatarBody, transition, autoFov);
    public final ActionSetting reset = new ActionSetting("Reset", this::resetPanelSettings);
    private final JsonObject panelDefaults = new JsonObject();

    public ClickGui() {
        super("clickgui", Category.RENDER, OPEN_KEY);
        INSTANCE = this;
        panelScreen.setVisibility(this::isThirdPerson);
        panelCamera.setVisibility(this::isThirdPerson);
        reset.setVisibility(this::isThirdPerson);
        panelScreen.save(panelDefaults);
        panelCamera.save(panelDefaults);
    }

    private static NumberSetting number(String name, double value, double min, double max, double step) {
        NumberSetting setting = new NumberSetting(name, value, min, max, step);
        setting.setValue(value);
        return setting;
    }

    public boolean isThirdPerson() { return mode.is("Third Person"); }

    public void resetPanelSettings() {
        panelScreen.load(panelDefaults.get(panelScreen.getName()));
        panelCamera.load(panelDefaults.get(panelCamera.getName()));
    }

    @Override public void registerSettings() {
        addSetting(language);
        addSetting(mode);
        addSetting(panelScreen);
        addSetting(panelCamera);
        addSetting(reset);
    }

    @Override
    protected void onEnable() {
        if (ClientBase.mc == null) {
            return;
        }
        if (ClientBase.mc.screen instanceof Sin30ClickGui screen) {
            screen.requestOpen();
        } else if (ClientBase.mc.screen == null) {
            ClientBase.mc.setScreen(new Sin30ClickGui());
        }
    }

    @Override
    protected void onDisable() {
        if (ClientBase.mc != null && ClientBase.mc.screen instanceof Sin30ClickGui screen) {
            screen.requestClose();
        }
    }
}
