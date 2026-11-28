package client.sin30.settings.impl;

import client.sin30.settings.Setting;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

public final class ActionSetting extends Setting<Runnable> {
    public ActionSetting(String name, Runnable action) { super(name, action); }
    public void run() { getValue().run(); }
    @Override public void save(JsonObject object) { }
    @Override public void load(JsonElement value) { }
}
