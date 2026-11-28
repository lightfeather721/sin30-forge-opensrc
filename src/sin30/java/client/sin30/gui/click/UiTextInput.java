package client.sin30.gui.click;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;

/** Single-line text editing shared by search, text values, numeric entry and config names. */
final class UiTextInput {
    private final int maxLength;
    private String text = "";
    private Consumer<String> onChange = text -> { };
    private Consumer<String> onSubmit = text -> { };
    private Runnable onCancel = () -> { };
    private long focusedAt;
    private boolean allSelected;

    UiTextInput(int maxLength) {
        this.maxLength = maxLength;
    }

    UiTextInput onChange(Consumer<String> listener) {
        onChange = listener;
        return this;
    }

    UiTextInput onSubmit(Consumer<String> listener) {
        onSubmit = listener;
        return this;
    }

    UiTextInput onCancel(Runnable listener) {
        onCancel = listener;
        return this;
    }

    String text() {
        return text;
    }

    void set(String value) {
        text = value == null ? "" : value.length() > maxLength ? value.substring(0, maxLength) : value;
        allSelected = false;
    }

    void selectAll() {
        allSelected = !text.isEmpty();
    }

    void focused() {
        focusedAt = System.currentTimeMillis();
    }

    /** @return true if the key was used; Enter submits, Escape cancels. */
    boolean keyPressed(int key, int modifiers) {
        boolean control = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
        switch (key) {
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (!text.isEmpty()) {
                    text = control || allSelected ? "" : text.substring(0, text.offsetByCodePoints(text.length(), -1));
                    allSelected = false;
                    onChange.accept(text);
                }
                return true;
            }
            case GLFW.GLFW_KEY_DELETE -> {
                if (allSelected) {
                    text = "";
                    allSelected = false;
                    onChange.accept(text);
                }
                return true;
            }
            case GLFW.GLFW_KEY_A -> {
                if (!control) return false;
                selectAll();
                return true;
            }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                onSubmit.accept(text);
                return true;
            }
            case GLFW.GLFW_KEY_ESCAPE -> {
                onCancel.run();
                return true;
            }
            case GLFW.GLFW_KEY_V -> {
                if (!control) return false;
                String clipboard = Minecraft.getInstance().keyboardHandler.getClipboard();
                if (clipboard != null) append(clipboard.replace("\r", "").replace("\n", ""));
                return true;
            }
            case GLFW.GLFW_KEY_C -> {
                if (!control) return false;
                Minecraft.getInstance().keyboardHandler.setClipboard(text);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    boolean charTyped(char character) {
        if (character < 32 || character == 127) return false;
        append(String.valueOf(character));
        return true;
    }

    private void append(String value) {
        if (value.isEmpty()) return;
        if (allSelected) {
            text = "";
            allSelected = false;
        }
        int room = maxLength - text.length();
        if (room <= 0) return;
        text += value.length() > room ? value.substring(0, room) : value;
        onChange.accept(text);
    }

    /** Draws text clipped from the left so the caret end stays visible, plus a blinking caret. */
    void render(UiDraw draw, float x, float centerY, float width, UiFont font, int color, boolean focused,
                String placeholder, int placeholderColor) {
        if (text.isEmpty() && !focused) {
            draw.textMid(placeholder, x, centerY, font, placeholderColor);
            return;
        }
        String shown = text;
        while (!shown.isEmpty() && font.width(shown) > width - 3.0f) {
            shown = shown.substring(shown.offsetByCodePoints(0, 1));
        }
        if (shown.isEmpty() && focused && text.isEmpty() && placeholder != null) {
            draw.textMid(placeholder, x, centerY, font, placeholderColor);
        }
        if (focused && allSelected) {
            draw.rect(x, centerY - font.height() * 0.5f, font.width(shown), font.height(), 1.0f,
                    UiTheme.alpha(UiTheme.ACCENT_DIM, (color >>> 24) / 255.0f * 0.65f));
        }
        draw.textMid(shown, x, centerY, font, color);
        if (focused && !allSelected && ((System.currentTimeMillis() - focusedAt) / 530L) % 2L == 0L) {
            float caretX = x + font.width(shown) + 1.0f;
            draw.rect(caretX, centerY - font.height() * 0.42f, 1.0f, font.height() * 0.84f, color);
        }
    }
}
