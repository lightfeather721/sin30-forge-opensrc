package client.sin30.modules.impl.player;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import client.sin30.modules.Category;
import client.sin30.modules.Module;

public final class NoRotate extends Module {
    public static NoRotate INSTANCE;
    private ViewSnapshot pendingView;
    private record ViewSnapshot(LocalPlayer player, ClientPacketListener connection,
                                float yaw, float pitch, float previousYaw, float previousPitch) {}

    public NoRotate() {
        super("NoRotate", Category.PLAYER);
        INSTANCE = this;
    }

    public static void beforePosition(ClientPacketListener listener) {
        NoRotate instance = INSTANCE;
        if (instance == null || mc == null || !mc.isSameThread()) return;
        instance.pendingView = null;
        if (!instance.isEnabled() || mc.player == null || listener != mc.getConnection()) return;
        LocalPlayer player = mc.player;
        instance.pendingView = new ViewSnapshot(player, listener, player.getYRot(), player.getXRot(),
                player.yRotO, player.xRotO);
    }

    public static void afterPosition(ClientPacketListener listener) {
        NoRotate instance = INSTANCE;
        if (instance == null || mc == null || !mc.isSameThread()) return;
        ViewSnapshot view = instance.pendingView;
        instance.pendingView = null;
        if (view == null || !instance.isEnabled() || mc.player != view.player()
                || listener != view.connection() || mc.getConnection() != view.connection()) return;
        // Vanilla has already sent the untouched correction acknowledgement/PosRot.
        view.player().setYRot(view.yaw());
        view.player().setXRot(view.pitch());
        view.player().yRotO = view.previousYaw();
        view.player().xRotO = view.previousPitch();
    }

    @Override
    protected void onDisable() {
        this.pendingView = null;
    }
}
