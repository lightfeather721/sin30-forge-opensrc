package client.sin30.manager;

import client.sin30.event.EventTarget;
import client.sin30.ClientBase;
import client.sin30.event.impl.ChatEvent;
import client.sin30.modules.impl.world.Nuker;
import client.sin30.modules.impl.world.Reconnect;
import client.sin30.utils.misc.ChatUtil;
import java.util.Locale;

/** Commands required to configure Nuker and invoke Reconnect. */
public final class WorldPortCommands {
    @EventTarget public void onChat(ChatEvent event) {
        String[] args = event.getMessage().trim().split("\\s+");
        String name = args[0].toLowerCase(Locale.ROOT);
        if (name.equals(".rc") || name.equals(".reconnect")) {
            event.setCancelled(true); execute(Reconnect::reconnectCurrentServer); return;
        }
        if (!name.equals(".nuker") && !name.equals(".breaktarget")) return;
        event.setCancelled(true);
        execute(() -> nuker(args));
    }
    private static void execute(Runnable action) {
        if (ClientBase.mc != null && !ClientBase.mc.isSameThread()) ClientBase.mc.execute(action);
        else action.run();
    }
    private static void nuker(String[] args) {
        Nuker nuker = Nuker.INSTANCE;
        if (nuker == null) return;
        if (args.length == 2 && args[1].equalsIgnoreCase("list")) {
            ChatUtil.print("Nuker targets: " + String.join(", ", nuker.getTargetBlockIds())); return;
        }
        if (args.length == 3 && (args[1].equalsIgnoreCase("add") || args[1].equalsIgnoreCase("delete"))) {
            ChatUtil.print(nuker.changeTargetBlock(args[2], args[1].equalsIgnoreCase("add")).message()); return;
        }
        ChatUtil.print(".nuker add <block ID> | .nuker delete <block ID> | .nuker list");
    }
}
