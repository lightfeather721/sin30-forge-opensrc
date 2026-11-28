package client.sin30.settings.impl;

import client.sin30.settings.Setting;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** ARGB, including the opacity selected in the color picker. */
public final class ColorSetting extends Setting<Integer> {
    public ColorSetting(String name, int argb) { super(name, argb); }
    @Override public void save(JsonObject object) { object.addProperty(getName(), getValue()); }
    @Override public void load(JsonElement value) { setValue(value.getAsInt()); }
}
