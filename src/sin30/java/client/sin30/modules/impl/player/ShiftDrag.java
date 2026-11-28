package client.sin30.modules.impl.player;

import client.sin30.modules.Category;
import client.sin30.modules.Module;





public class ShiftDrag extends Module {
    public static ShiftDrag INSTANCE;

    public ShiftDrag() {
        super("ShiftDrag", Category.PLAYER);
        INSTANCE = this;
    }
}
