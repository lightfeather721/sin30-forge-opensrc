package client.sin30.settings.impl;

import client.sin30.settings.Setting;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

public final class KeybindSetting extends Setting<Integer> {
    public KeybindSetting(String name, int key) { super(name, key); }
    @Override public void setValue(Integer key) {
        if (key != null && key >= 0 && key <= 348) super.setValue(key);
    }
    @Override public void save(JsonObject object) { object.addProperty(getName(), getValue()); }
    @Override public void load(JsonElement value) { setValue(value.getAsInt()); }
}
