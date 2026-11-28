package client.sin30.gui.click;

/** Per-frame state shared by every widget of the FA interface. */
final class UiContext {
    final Sin30ClickGui gui;
    /** Set by the screen each frame; the game draws through the Canvas, previews through Java2D. */
    UiDraw draw;
    float mouseX;
    float mouseY;
    float dt;
    /** Raw screen mouse movement in design units, unaffected by the panel's projection. */
    double dragDeltaX;
    /** False while the cursor is over a popup, so widgets underneath don't light up. */
    boolean hoverEnabled = true;

    UiContext(Sin30ClickGui gui) {
        this.gui = gui;
    }

    boolean hovered(float x, float y, float w, float h) {
        return hoverEnabled && mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
    }

    static boolean inside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
