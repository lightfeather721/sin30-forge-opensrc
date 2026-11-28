package client.sin30.modules.impl.world;

import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.utils.misc.ChatUtil;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.chat.Component;

/** One-shot reconnect to the current multiplayer address. */
public final class Reconnect extends Module {
    public Reconnect() { super("Reconnect", Category.WORLD); }

    @Override protected void onEnable() {
        try { reconnectCurrentServer(); } finally { setEnabled(false); }
    }

    public static boolean reconnectCurrentServer() {
        if (mc == null) return false;
        ServerData server = mc.getCurrentServer();
        if (server == null || server.ip == null || server.ip.isBlank()) {
            ChatUtil.print("Not connected to a multiplayer server."); return false;
        }
        // ConnectScreen owns the vanilla clearLevel call. Queue the whole sequence so
        // that clearLevel and Sin30's render-resource teardown run after this mouse callback,
        // rather than invalidating OpenGL state in the middle of the current frame.
        mc.tell(() -> {
            if (mc.getConnection() != null) {
                Connection connection = mc.getConnection().getConnection();
                connection.setListener(new PacketListener() {
                    @Override public void onDisconnect(Component reason) { }
                    @Override public boolean isAcceptingMessages() { return false; }
                });
                connection.disconnect(Component.literal("Reconnecting"));
            }
            ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(server.ip), server, false);
            ChatUtil.print("Reconnecting to " + server.ip + "...");
        });
        return true;
    }
}
