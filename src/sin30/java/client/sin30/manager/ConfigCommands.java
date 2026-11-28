package client.sin30.manager;

import client.sin30.ClientBase;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.ChatEvent;
import client.sin30.utils.misc.ChatUtil;
import java.io.IOException;
import java.util.NoSuchElementException;

/** Local configuration commands. Named profile files are changed by the GUI's Save action. */
public final class ConfigCommands {
    private final RuntimeConfig config;

    public ConfigCommands(RuntimeConfig config) { this.config = config; }

    @EventTarget public void onChat(ChatEvent event) {
        String message = event.getMessage().trim();
        String[] command = message.split("\\s+", 2);
        if (!command[0].equalsIgnoreCase(".config")) return;
        event.setCancelled(true);
        String args = command.length == 2 ? command[1].trim() : "";
        Runnable action = () -> execute(args);
        if (ClientBase.mc != null && !ClientBase.mc.isSameThread()) ClientBase.mc.execute(action);
        else action.run();
    }

    private void execute(String args) {
        try {
            if (args.equalsIgnoreCase("reset")) {
                config.resetCurrent();
                ChatUtil.print("Current configuration reset to defaults. Saved profiles retained.");
                return;
            }
            if (args.equalsIgnoreCase("folder")) {
                RuntimeConfig.openSavedDirectory();
                ChatUtil.print("Config folder: " + RuntimeConfig.savedDirectory());
                return;
            }
            String[] parts = args.split("\\s+");
            if (parts.length >= 2 && parts[parts.length - 1].equalsIgnoreCase("reset")) {
                String module = String.join(" ", java.util.Arrays.copyOf(parts, parts.length - 1));
                config.resetModule(module);
                ChatUtil.print("Reset settings: " + module);
                return;
            }
            ChatUtil.print(".config reset | .config <module name> reset | .config folder");
        } catch (NoSuchElementException e) {
            ChatUtil.print("Unknown module: " + args.replaceFirst("(?i)\\s+reset$", ""));
        } catch (IOException | RuntimeException e) {
            ChatUtil.print("Config command failed: " + e.getMessage());
        }
    }
}
