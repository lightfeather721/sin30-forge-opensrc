package client.sin30.gui.click;

/**
 * Shared animated charcoal/ivory palette, metrics and glyphs. Colors are ARGB.
 */
final class UiTheme {
    // ── Surfaces ────────────────────────────────────────────────────────────
    static int WINDOW, HEADER_TOP, HEADER, FOOTER, DIVIDER, GROUP, GROUP_BORDER, FIELD,
            FIELD_HOVER, TAB_ACTIVE, POPUP, POPUP_BORDER, SHADOW, SHADE, SCROLLBAR;

    // ── Text ────────────────────────────────────────────────────────────────
    static int LOGO, TITLE, LABEL, LABEL_HOVER, LABEL_DISABLED, MUTED, FIELD_TEXT,
            FIELD_TEXT_HOVER, TAB_TEXT, TAB_TEXT_HOVER, TAB_TEXT_ACTIVE, SIDE_TEXT,
            SIDE_TEXT_ENABLED, SIDE_TEXT_ACTIVE, ICON, ICON_FAINT, ICON_HOVER, CHEVRON;
    static final int TICK = 0xFFF6F6F6;

    // ── Accents ─────────────────────────────────────────────────────────────
    static int ACCENT, ACCENT_DIM, ORANGE, TEAM;
    private static boolean light;
    private static float lightness, from, elapsed = .26f;
    static { palette(0); }

    static boolean light() { return light; }
    static float lightness() { return lightness; }
    static void mode(boolean value, boolean animate) {
        light = value;
        from = lightness;
        elapsed = animate ? 0 : .26f;
        if (!animate) { lightness = light ? 1 : 0; palette(lightness); }
    }
    static void advance(float dt) {
        if (elapsed >= .26f) return;
        elapsed = Math.min(.26f, elapsed + Math.max(0, dt));
        float t = elapsed / .26f;
        t = t * t * (3 - 2 * t);
        lightness = from + ((light ? 1 : 0) - from) * t;
        palette(lightness);
    }
    private static void palette(float t) {
        WINDOW = mix(0xB8151515, 0xDCF2F1EE, t);
        HEADER_TOP = mix(0x60191919, 0x90FFFFFF, t);
        HEADER = mix(0x401C1C1C, 0x60FAF9F6, t);
        FOOTER = mix(0x501C1C1C, 0x70F7F6F2, t);
        DIVIDER = mix(0xFF111111, 0xFFCECCC7, t);
        GROUP = mix(0x501C1C1C, 0x50FFFFFF, t);
        GROUP_BORDER = mix(0xFF222222, 0xFFCFCDC7, t);
        FIELD = mix(0xFF161616, 0xFFE6E3DD, t);
        FIELD_HOVER = mix(0xFF191919, 0xFFDEDAD3, t);
        TAB_ACTIVE = mix(0xFF222222, 0xFFDEDAD3, t);
        POPUP = mix(0xFF1C1C1C, 0xFFF5F3EF, t);
        POPUP_BORDER = mix(0xFF242424, 0xFFD1CEC7, t);
        SHADOW = mix(0x8C000000, 0x30000000, t);
        SHADE = mix(0xB0101010, 0x18000000, t);
        SCROLLBAR = mix(0xFF333333, 0xFFB1ABA2, t);
        LOGO = ink(0xFFF2F0F5, 0xFF262522, t);
        TITLE = ink(0xFFEDEDED, 0xFF2F2C27, t);
        LABEL = ink(0xFFE4E4E4, 0xFF39352F, t);
        LABEL_HOVER = ink(0xFFF4F4F4, 0xFF211E1A, t);
        LABEL_DISABLED = ink(0xFF3A3A3A, 0xFFAAA59D, t);
        MUTED = ink(0xFF666666, 0xFF7B756B, t);
        FIELD_TEXT = ink(0xFF686868, 0xFF70695F, t);
        FIELD_TEXT_HOVER = ink(0xFF959595, 0xFF5C554A, t);
        TAB_TEXT = ink(0xFF666666, 0xFF797267, t);
        TAB_TEXT_HOVER = ink(0xFF9A9A9A, 0xFF554B3E, t);
        TAB_TEXT_ACTIVE = ink(0xFFEAEAEA, 0xFF352C21, t);
        SIDE_TEXT = ink(0xFF666666, 0xFF797267, t);
        SIDE_TEXT_ENABLED = ink(0xFF9C9C9C, 0xFF5C5244, t);
        SIDE_TEXT_ACTIVE = ink(0xFFEDEDED, 0xFF382E22, t);
        ICON = ink(0xFF6A6A6A, 0xFF796E60, t);
        ICON_FAINT = ink(0xFF444444, 0xFF9C9388, t);
        ICON_HOVER = ink(0xFFD2D2D2, 0xFF483A29, t);
        CHEVRON = ink(0xFFCACACA, 0xFF65533F, t);
        ACCENT = mix(0xFFFF615A, 0xFFCA4942, t);
        ACCENT_DIM = mix(0xFF8A3A36, 0xFFB86C63, t);
        ORANGE = mix(0xFFF5A35D, 0xFF965315, t);
        TEAM = mix(0xFF63D7E3, 0xFF2B93A7, t);
    }

    /** Keep text legible while the material passes through middle grey. */
    private static int ink(int dark, int light, float t) {
        if (t < .40f) return mix(dark, 0xFFFFFFFF, smooth(t / .40f));
        if (t < .46f) return mix(0xFFFFFFFF, 0xFF111111, smooth((t - .40f) / .06f));
        return mix(0xFF111111, light, smooth((t - .46f) / .54f));
    }
    private static float smooth(float t) { return t * t * (3 - 2 * t); }

    // ── Metrics ─────────────────────────────────────────────────────────────
    // The main panel plus Preview and gap totals 678x382 design units, smaller than the
    // old 744x540 window. Sin30ClickGui scales both panels together to fit the screen.
    static final float DEFAULT_W = 458.0f;
    static final float DEFAULT_H = 382.0f;
    static final float MIN_W = 380.0f;
    static final float MIN_H = 300.0f;
    static final float MAX_W = 508.0f;
    static final float MAX_H = 440.0f;
    static final float PREVIEW_W = 206.0f;
    static final float PREVIEW_GAP = 14.0f;
    static final float RADIUS = 4.0f;
    static final float HEADER_H = 40.0f;
    static final float FOOTER_H = 22.0f;
    static final float SIDEBAR_W = 98.0f;
    static final float CONTENT_PAD = 10.0f;
    static final float GROUP_RADIUS = 3.5f;
    /** Group top to the first row; the title sits on the top edge itself. */
    static final float GROUP_TITLE_H = 15.0f;
    static final float GROUP_BOTTOM = 10.0f;
    static final float ROW_H = 25.5f;
    static final float ROW_PAD = 15.0f;
    static final float FIELD_W = 72.0f;
    static final float FIELD_H = 19.0f;
    static final float SLIDER_H = 13.0f;
    static final float FIELD_RADIUS = 2.5f;
    static final float CHECK = 10.5f;
    static final float CHIP_W = 17.5f;
    static final float CHIP_H = 9.0f;
    static final float GEAR = 10.5f;

    // ── Lucide glyphs ───────────────────────────────────────────────────────
    static final String I_PLAYER = "\uE19E";
    static final String I_GEAR = "\uE157";
    static final String I_SEARCH = "\uE154";
    static final String I_SAVE = "\uE150";
    static final String I_FOLDER = "\uE0DC";
    static final String I_INFO = "\uE0FE";
    static final String I_CHEVRON_DOWN = "\uE071";
    static final String I_CHEVRON_UP = "\uE074";
    static final String I_CHECK = "\uE070";
    static final String I_COPY = "\uE0A2";
    static final String I_PASTE = "\uE3EB";
    static final String I_CLOSE = "\uE1B1";
    static final String I_PLUS = "\uE140";
    static final String I_KEYBOARD = "\uE283";
    static final String I_EYE = "\uE0BE";
    static final String I_EYE_OFF = "\uE0BF";

    private UiTheme() {
    }

    /** Swapped by previews rendered outside the game. */
    static UiFont.Provider fonts = UiFont.GAME;

    static UiFont logo() { return fonts.logo(); }
    static UiFont tab() { return fonts.tab(); }
    static UiFont title() { return fonts.title(); }
    static UiFont targetName() { return fonts.targetName(); }
    static UiFont label() { return fonts.label(); }
    static UiFont field() { return fonts.field(); }
    static UiFont small() { return fonts.small(); }
    static UiFont health() { return fonts.health(); }
    static UiFont icon(float size) { return fonts.icon(size); }

    /** Multiplies the alpha channel. */
    static int alpha(int argb, float alpha) {
        int a = Math.round((argb >>> 24) * Math.max(0.0f, Math.min(1.0f, alpha)));
        return (argb & 0x00FFFFFF) | a << 24;
    }

    static int mix(int from, int to, float amount) {
        float t = Math.max(0.0f, Math.min(1.0f, amount));
        int a = Math.round(((from >>> 24) & 255) + (((to >>> 24) & 255) - ((from >>> 24) & 255)) * t);
        int r = Math.round(((from >> 16) & 255) + (((to >> 16) & 255) - ((from >> 16) & 255)) * t);
        int g = Math.round(((from >> 8) & 255) + (((to >> 8) & 255) - ((from >> 8) & 255)) * t);
        int b = Math.round((from & 255) + ((to & 255) - (from & 255)) * t);
        return a << 24 | r << 16 | g << 8 | b;
    }

    static String fit(String text, UiFont font, float width) {
        if (text == null) return "";
        if (font.width(text) <= width) return text;
        String ellipsis = "...";
        int end = text.length();
        while (end > 0 && font.width(text.substring(0, end) + ellipsis) > width) end--;
        return end <= 0 ? ellipsis : text.substring(0, end).stripTrailing() + ellipsis;
    }
}
