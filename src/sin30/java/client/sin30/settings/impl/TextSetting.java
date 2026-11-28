package client.sin30.settings.impl;

import client.sin30.settings.Setting;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

public class TextSetting extends Setting<String> {
    public TextSetting(String name, String value) { super(name, value); }
    @Override public void setValue(String value) {
        super.setValue(value == null ? "" : value.codePoints().filter(c -> !Character.isISOControl(c))
                .limit(128).collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString());
    }
    @Override public void save(JsonObject object) { object.addProperty(getName(), getValue()); }
    @Override public void load(JsonElement value) {
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) setValue(value.getAsString());
    }
}
