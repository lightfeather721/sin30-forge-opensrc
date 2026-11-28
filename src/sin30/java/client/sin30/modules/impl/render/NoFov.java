package client.sin30.modules.impl.render;

import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.settings.impl.NumberSetting;





public class NoFov extends Module {
    public static NoFov INSTANCE;

    public final ModeSetting modeSetting = new ModeSetting("Mode", "Constant", "Custom")
            .withDefault("Constant");
    public final NumberSetting fovSetting = new NumberSetting(
            "FOV", 90, 1, 179, 1, () -> modeSetting.is("Constant"));
    public final NumberSetting multiplierSetting = new NumberSetting(
            "Multiplier", 0.0, 0.0, 1.5, 0.05, () -> modeSetting.is("Custom"));

    public NoFov() {
        super("NoFov", Category.RENDER);
        INSTANCE = this;
    }

    public boolean isConstant() {
        return modeSetting.is("Constant");
    }

    public double getDisplayedFov(double originalFov, double baseFov) {
        if (!isEnabled()) return originalFov;
        if (isConstant()) return fovSetting.getValue().doubleValue();
        double originalMultiplier = originalFov / Math.max(1.0, baseFov);
        double adjustedMultiplier = 1.0 + (originalMultiplier - 1.0) * multiplierSetting.getValue().doubleValue();
        return baseFov * Math.max(0.1, adjustedMultiplier);
    }
}
