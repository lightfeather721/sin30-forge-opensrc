package client.sin30.modules.impl.render;

import client.sin30.modules.Category;
import client.sin30.modules.Module;


public final class NoCamClip extends Module {
    public static NoCamClip INSTANCE;

    public NoCamClip() {
        super("NoCamClip", Category.RENDER);
        INSTANCE = this;
    }
}
