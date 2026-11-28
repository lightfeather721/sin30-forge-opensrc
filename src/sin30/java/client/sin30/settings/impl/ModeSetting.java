package client.sin30.settings.impl;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.Getter;
import client.sin30.settings.Setting;
import client.sin30.settings.SettingVisibility;

public class ModeSetting
extends Setting<String> {
    @Getter
    private final String[] modes;

    public ModeSetting(String string, String ... stringArray) {
        super(string, null);
        this.modes = stringArray;
    }

    public ModeSetting withVisibility(SettingVisibility settingVisibility) {
        this.setVisibility(settingVisibility);
        return this;
    }

    public ModeSetting withDefault(String string) {
        if (!java.util.Arrays.asList(modes).contains(string)) throw new IllegalArgumentException(getName() + ": invalid default " + string);
        this.setValue(string);
        return this;
    }

    public boolean is(String string) {
        return string.equals(this.getValue());
    }

    @Override
    public void setValue(String value) {
        if (value == null || !java.util.Arrays.asList(modes).contains(value)) return;
        super.setValue(value);
    }

    @Override
    public void save(JsonObject jsonObject) {
        jsonObject.addProperty(this.getName(), this.getValue());
    }

    @Override
    public void load(JsonElement jsonElement) {
        if (jsonElement.isJsonPrimitive() && jsonElement.getAsJsonPrimitive().isString()) this.setValue(jsonElement.getAsString());
    }

    }
