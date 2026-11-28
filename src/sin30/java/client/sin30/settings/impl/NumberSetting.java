package client.sin30.settings.impl;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.Getter;
import client.sin30.settings.Setting;
import client.sin30.settings.SettingVisibility;

public class NumberSetting
extends Setting<Number> {
    @Getter
    private final Number min;
    @Getter
    private final Number max;
    @Getter
    private final Number step;

    public NumberSetting(String name, Number number, Number min, Number max, Number step) {
        super(name, number);
        this.min = min;
        this.max = max;
        this.step = step;
    }

    public NumberSetting(String name, Number number, Number min, Number max, Number step, SettingVisibility settingVisibility) {
        super(name, number, settingVisibility);
        this.min = min;
        this.max = max;
        this.step = step;
    }

    @Override
    public void save(JsonObject jsonObject) {
        jsonObject.addProperty(this.getName(), this.getValue());
    }

    @Override
    public void load(JsonElement jsonElement) {
        this.setValue(jsonElement.getAsNumber());
    }

    @Override
    public void setValue(Number value) {
        double number = value.doubleValue();
        if (!Double.isFinite(number)) return;
        double low = min.doubleValue(), high = max.doubleValue(), increment = step.doubleValue();
        number = Math.max(low, Math.min(high, number));
        if (increment > 0) number = low + Math.round((number - low) / increment) * increment;
        super.setValue(Math.max(low, Math.min(high, number)));
    }

    }
