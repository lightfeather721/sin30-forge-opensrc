package client.sin30.utils.misc;

import lombok.Generated;
import java.util.List;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import client.sin30.ClientBase;

public final class ChatUtil
extends ClientBase {
    public static void addMessage(Component component) {
        ChatComponent chatComponent = mc.gui.getChat();
        chatComponent.addMessage(component);
    }

    /** Replaces only the caller's stored entry, preserving all other chat history. */
    @SuppressWarnings("unchecked")
    public static boolean replaceMessage(Component previous, Component replacement) {
        if (previous == null) return false;
        ChatComponent chat = mc.gui.getChat();
        try {
            List<GuiMessage> messages = (List<GuiMessage>) ReflectionUtil.getInstanceField(chat, "allMessages");
            for (int i = 0; i < messages.size(); i++) {
                GuiMessage message = messages.get(i);
                if (message.content() != previous) continue;
                messages.set(i, new GuiMessage(mc.gui.getGuiTicks(), replacement,
                        message.signature(), message.tag()));
                chat.rescaleChat();
                return true;
            }
        } catch (RuntimeException exception) {
            logger.error("Failed to replace a repeated chat notice", exception);
        }
        return false;
    }

    public static void print(String message) {
        ChatUtil.print(true, message);
    }

    public static void print(boolean withPrefix, String message) {
        ChatUtil.addMessage(Component.nullToEmpty((withPrefix ? "§7[§bsin30°§7] " : "") + message));
    }

    @Generated
    private ChatUtil() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }
}
