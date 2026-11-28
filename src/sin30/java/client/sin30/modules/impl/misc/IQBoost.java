package client.sin30.modules.impl.misc;

import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.utils.misc.Triple;
import client.sin30.utils.misc.TripleProvider;


public final class IQBoost extends Module implements TripleProvider {
    public final NumberSetting iq = new NumberSetting("IQ", 0, -250, 250, 1);

    public IQBoost() {
        super("IQBoost", Category.MISC);
    }

    @Override
    public Triple<String, String, Boolean> getTriple() {
        if (!this.isEnabled()) return null;
        return new Triple<>(this.getName(), String.valueOf(this.iq.getValue().intValue()), true);
    }
}
