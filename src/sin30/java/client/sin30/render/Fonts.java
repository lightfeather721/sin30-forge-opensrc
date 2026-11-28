package client.sin30.render;

import java.awt.Font;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import client.sin30.utils.misc.Assets;

public final class Fonts {
    private static final Map<String, FontRenderer> fontRendererCache = new HashMap<>();
    private static final Map<String, CustomFont> customFontCache = new HashMap<>();
    private static final Map<String, Font> awtFontCache = new HashMap<>();

    public static FontRenderer getRenderer(String name, float size, FontFormat format) {
        String key = name + "-" + size;
        return fontRendererCache.computeIfAbsent(key, k -> new FontRenderer(name, size));
    }

    public static FontRenderer getRenderer(String name, float size) {
        return getRenderer(name, size, detectFormat(name));
    }

    public static synchronized FontRenderer getStyledRenderer(String name, float size, int style) {
        if (style == Font.PLAIN) return getRenderer(name, size);
        String key = name + "-" + size + "-style-" + style;
        return fontRendererCache.computeIfAbsent(key, ignored -> new FontRenderer(getCustomFont(name, size, style), size));
    }

    public static synchronized CustomFont getCustomFont(String name, float size) {
        return getCustomFont(name, size, Font.PLAIN);
    }

    private static CustomFont getCustomFont(String name, float size, int style) {
        String key = name + "-" + size + "-style-" + style;
        CustomFont customFont = customFontCache.get(key);
        if (customFont != null) {
            return customFont;
        }
        try {
            Font font = awtFontCache.computeIfAbsent(name, Fonts::loadAwtFont);
            if (font == null) return null;
            // The caller's size is already expressed in GUI pixels.  CustomFont performs
            // its own render-target scaling, so halving it here made every ClickGUI label
            // render at half the requested size and shifted its measured baseline.
            Font derived = font.deriveFont(style, size);
            CustomFont cf = new CustomFont(derived, size);
            customFontCache.put(key, cf);
            return cf;
        } catch (Exception exception) {
            exception.printStackTrace();
            return null;
        }
    }

    private static Font loadAwtFont(String name) {
        try (InputStream stream = Assets.open("/assets/sin30/fonts/" + name)) {
            if (stream == null) {
                return null;
            }
            return Font.createFont(Font.TRUETYPE_FONT, stream);
        } catch (Exception exception) {
            exception.printStackTrace();
            return null;
        }
    }

    
    static synchronized Font getFontForChar(Font primary, char character) {
        if (primary.canDisplay(character)) return primary;
        for (String name : new String[]{"GoogleSans.ttf", "pingfang_sc_regular.ttf"}) {
            Font fallback = awtFontCache.computeIfAbsent(name, Fonts::loadAwtFont);
            if (fallback != null && fallback.canDisplay(character)) {
                return fallback.deriveFont(primary.getStyle(), primary.getSize2D());
            }
        }
        return primary;
    }

    /** Matches the bundled-font fallback and the current char-based glyph atlas. */
    public static synchronized boolean canDisplayCodePoint(String name, int codepoint) {
        if (codepoint < 0 || codepoint > Character.MAX_VALUE || Character.isSurrogate((char) codepoint)
                || codepoint == 0xFFFD) return false;
        Font primary = awtFontCache.computeIfAbsent(name, Fonts::loadAwtFont);
        return primary != null && getFontForChar(primary, (char) codepoint).canDisplay((char) codepoint);
    }

    private static FontFormat detectFormat(String name) {
        int dotIndex = name.lastIndexOf(46);
        if (dotIndex < 0) {
            return FontFormat.UNKNOWN;
        }
        return FontFormat.fromExtension(name.substring(dotIndex + 1));
    }
}
