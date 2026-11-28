package client.sin30.modules.impl.render;

import client.sin30.modules.Category;
import client.sin30.modules.Module;


public class NoBlinded extends Module {
    public static NoBlinded INSTANCE;

    public NoBlinded() {
        super("NoBlinded", Category.RENDER);
        INSTANCE = this;
    }
}
