package client.sin30.settings.impl;

import client.sin30.settings.Setting;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;

public class GroupSetting extends Setting<List<Setting<?>>> {
    public GroupSetting(String name, Setting<?>... members) { super(name, List.of(members)); }
    @Override public void save(JsonObject object) {
        JsonObject group = new JsonObject();
        getValue().forEach(member -> member.save(group));
        object.add(getName(), group);
    }
    @Override public void load(JsonElement value) {
        if (!value.isJsonObject()) return;
        JsonObject group = value.getAsJsonObject();
        for (var member : getValue()) {
            if (group.has(member.getName())) member.load(group.get(member.getName()));
        }
    }
}
