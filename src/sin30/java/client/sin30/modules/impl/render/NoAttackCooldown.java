package client.sin30.modules.impl.render;

import client.sin30.modules.Category;
import client.sin30.modules.Module;


public class NoAttackCooldown extends Module {
    public static NoAttackCooldown INSTANCE;

    public NoAttackCooldown() {
        super("NoAttackCooldown", Category.RENDER);
        INSTANCE = this;
    }
}
