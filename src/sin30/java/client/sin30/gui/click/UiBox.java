package client.sin30.gui.click;

/** Anything laid out in the content masonry: module groups and the Render tab's preview. */
abstract class UiBox {
    abstract float targetHeight();

    abstract void place(float targetX, float targetY, boolean snap);

    abstract float targetY();

    /** {@code originX/originY} is the content origin minus scroll; anything outside the view band is skipped. */
    abstract void render(UiContext ctx, float originX, float originY, float width, float viewTop, float viewBottom,
                         float alpha);

    abstract boolean mouseClicked(UiContext ctx, double mx, double my, int button);

    abstract void mouseDragged(UiContext ctx, double mx, double my);

    abstract void mouseReleased();

    abstract boolean mouseScrolled(UiContext ctx, double mx, double my, double amount);
}
