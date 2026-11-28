package client.sin30.gui.click;

import client.sin30.render.FontPresets;
import client.sin30.render.FontRenderer;

/** Google Sans backed font metrics for every imported widget. */
interface UiFont {
    float width(String text);
    float height();
    float LOGO = 15.0f, TAB = 9.4f, TITLE = 10.0f, LABEL = 9.8f, FIELD = 9.6f, SMALL = 8.8f,
            TARGET_NAME = 12.0f, HEALTH = 16.0f;

    interface Provider {
        UiFont logo(); UiFont tab(); UiFont title(); UiFont label(); UiFont field(); UiFont small();
        default UiFont targetName() { return title(); }
        default UiFont health() { return title(); }
        UiFont icon(float size);
        default UiFont scoreboard(int style) { return title(); }
    }

    record Game(FontRenderer font) implements UiFont {
        @Override public float width(String text) { return font.getWidth(text); }
        @Override public float height() { return Math.max(1.0f, font.getMetrics().getLineHeight()); }
    }

    Provider GAME = new Provider() {
        private UiFont text(float size) { return new Game(FontPresets.googleSans(size)); }
        @Override public UiFont logo() { return text(LOGO); }
        @Override public UiFont tab() { return text(TAB); }
        @Override public UiFont title() { return text(TITLE); }
        @Override public UiFont targetName() { return text(TARGET_NAME); }
        @Override public UiFont scoreboard(int style) {
            return new Game(client.sin30.render.Fonts.getStyledRenderer("GoogleSans.ttf", TITLE, style));
        }
        @Override public UiFont label() { return text(LABEL); }
        @Override public UiFont field() { return text(FIELD); }
        @Override public UiFont small() { return text(SMALL); }
        @Override public UiFont health() { return text(HEALTH); }
        @Override public UiFont icon(float size) { return new Game(FontPresets.lucide(size)); }
    };
}
