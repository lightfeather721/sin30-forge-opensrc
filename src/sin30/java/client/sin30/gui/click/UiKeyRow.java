package client.sin30.gui.click;

import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;


import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** Key binding field: click, then press a key; Escape, Delete or Backspace clears it. */
final class UiKeyRow extends UiRow implements UiKeySink {
    private final IntSupplier getter;
    private final IntConsumer setter;
    private boolean binding;

    UiKeyRow(Value<?> value, String label, IntSupplier getter, IntConsumer setter) {
        super(value, label);
        this.getter = getter;
        this.setter = setter;
    }

    static String keyName(int key) {
        if (key <= 0) return "None";
        // Minecraft's localized names for modifier keys can begin with a glyph such as
        // U+21E7. Google Sans intentionally has no keyboard-symbol glyph, so that first
        // character becomes a tofu box. Keep the compact ASCII labels used by the GUI.
        String modifier = switch (key) {
            case GLFW.GLFW_KEY_LEFT_SHIFT -> "LShift";
            case GLFW.GLFW_KEY_RIGHT_SHIFT -> "RShift";
            case GLFW.GLFW_KEY_LEFT_CONTROL -> "LCtrl";
            case GLFW.GLFW_KEY_RIGHT_CONTROL -> "RCtrl";
            case GLFW.GLFW_KEY_LEFT_ALT -> "LAlt";
            case GLFW.GLFW_KEY_RIGHT_ALT -> "RAlt";
            case GLFW.GLFW_KEY_LEFT_SUPER -> "LSuper";
            case GLFW.GLFW_KEY_RIGHT_SUPER -> "RSuper";
            case GLFW.GLFW_KEY_MENU -> "Menu";
            default -> null;
        };
        if (modifier != null) return modifier;
        try {
            String name = InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
            return name == null || name.isEmpty() ? "?" : name;
        } catch (RuntimeException exception) {
            return "?";
        }
    }

    @Override
    protected void draw(UiContext ctx, float x, float centerY, float w, float alpha) {
        UiFont font = UiTheme.field();
        String text = binding ? "..." : keyName(getter.getAsInt());
        float fw = Math.max(40.0f, font.width(text) + 18.0f);
        float fh = UiTheme.FIELD_H;
        float fx = fieldX(fw), fy = fieldY();
        drawLabel(ctx, x, centerY, fx - x - UiTheme.ROW_PAD - 6.0f, alpha);
        boolean hot = binding || ctx.hovered(fx, fy, fw, fh);
        ctx.draw.rect(fx, fy, fw, fh, UiTheme.FIELD_RADIUS, UiTheme.alpha(hot ? UiTheme.FIELD_HOVER : UiTheme.FIELD, alpha));
        int color = binding ? UiTheme.ACCENT : hot ? UiTheme.FIELD_TEXT_HOVER : UiTheme.FIELD_TEXT;
        ctx.draw.textCenter(text, fx + fw * 0.5f, centerY, font, UiTheme.alpha(color, alpha));
        lastFieldX = fx;
        lastFieldW = fw;
    }

    private float lastFieldX, lastFieldW;

    @Override
    boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        if (!shown || !UiContext.inside(mx, my, lastFieldX, fieldY(), lastFieldW, UiTheme.FIELD_H)) return false;
        if (button == 1) {
            setter.accept(0);
            binding = false;
            ctx.gui.focus(null);
            return true;
        }
        if (button != 0) return false;
        binding = !binding;
        ctx.gui.focus(binding ? this : null);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int modifiers) {
        if (!binding) return false;
        boolean clear = key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE;
        setter.accept(clear ? 0 : key);
        binding = false;
        return true;
    }

    @Override
    public void focusLost() {
        binding = false;
    }
}
