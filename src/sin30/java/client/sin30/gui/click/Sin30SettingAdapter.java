package client.sin30.gui.click;

import client.sin30.modules.Module;
import client.sin30.settings.Setting;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.settings.impl.MultiSelectSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.settings.impl.ActionSetting;
import client.sin30.settings.impl.ColorSetting;
import client.sin30.settings.impl.GroupSetting;
import client.sin30.settings.impl.KeybindSetting;
import client.sin30.settings.impl.TextSetting;

import java.util.ArrayList;
import java.util.List;

/** Converts every sin30 Setting into the upstream row vocabulary. */
final class Sin30SettingAdapter {
    private Sin30SettingAdapter() { }

    static List<Value<?>> values(Module module) {
        List<Value<?>> result = new ArrayList<>();
        for (Setting<?> setting : module.getSettings()) {
            Value<?> value = value(setting);
            if (value != null) result.add(value);
        }
        return result;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static Value<?> value(Setting<?> setting) {
        Value<?> value = rawValue(setting);
        if (value != null) value.setAvailability(setting.getVisibility()::displayable);
        return value;
    }

    private static Value<?> rawValue(Setting<?> setting) {
        String name = setting.getName();
        if (setting instanceof TextSetting text) return new TextValue(name, text::getValue, text::setValue);
        if (setting instanceof ColorSetting color) return new ColorValue(name, color::getValue, color::setValue) {
            @Override boolean isRainbowAllowed() { return false; }
        };
        if (setting instanceof KeybindSetting key) return new KeyValue(name, key::getValue, key::setValue);
        if (setting instanceof ActionSetting action) return new ActionValue(name, action::run);
        if (setting instanceof GroupSetting group) {
            List<Value<?>> members = new ArrayList<>();
            for (Setting<?> member : group.getValue()) {
                Value<?> value = value(member);
                if (value != null) members.add(value);
            }
            return new GroupValue(name, members);
        }
        if (setting instanceof BooleanSetting bool) {
            BoolValue value = new BoolValue(name, bool::getValue, raw -> bool.setValue(raw));
            return value;
        }
        if (setting instanceof ModeSetting mode) {
            String[] modes = mode.getModes();
            ModeValue value = new ModeValue(name, mode::getValue, raw -> mode.setValue(raw), modes);
            return value;
        }
        if (setting instanceof NumberSetting number) {
            NumberValue value = new NumberValue(name, () -> number.getValue().doubleValue(),
                    raw -> number.setValue(raw), number.getMin().doubleValue(), number.getMax().doubleValue(),
                    number.getStep().doubleValue());
            return value;
        }
        if (setting instanceof MultiSelectSetting multi) {
            List<BoolValue> options = new ArrayList<>();
            for (String option : multi.getOptions()) {
                options.add(new BoolValue(option, () -> multi.isSelected(option), selected -> {
                    List<String> current = multi.getValue();
                    if (selected && !current.contains(option)) current.add(option);
                    if (!selected) current.remove(option);
                }));
            }
            MultiBoolValue value = new MultiBoolValue(name, options);
            return value;
        }
        return null;
    }
}
