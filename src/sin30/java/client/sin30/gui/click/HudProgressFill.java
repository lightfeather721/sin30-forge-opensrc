package client.sin30.gui.click;

/** TargetHUD-style background fill for progress-bearing single-panel HUDs. */
final class HudProgressFill {
    private HudProgressFill() { }

    static void draw(UiDraw draw, float x, float y, float width, float height,
                     float ratio, int accent) {
        if (width <= 2.0f || height <= 2.0f) return;
        float boundary = boundary(x, width, ratio);
        float top = y + 1.0f;
        float bottom = y + height - 1.0f;
        float rowHeight = 1.25f;
        int liquidTop = UiTheme.mix(accent, 0xFFFFA09A, 0.18f);
        int liquidBottom = UiTheme.mix(UiTheme.ACCENT_DIM, 0xFF7A2527, 0.16f);
        try (var clip = draw.clip(x + 1.0f, y + 1.0f, width - 2.0f, height - 2.0f)) {
            for (float rowY = top; rowY < bottom; rowY += rowHeight) {
                float normalizedY = (rowY - top) / Math.max(1.0f, bottom - top);
                float fillWidth = boundary - x - 1.0f;
                if (fillWidth > 0.0f) {
                    int liquid = UiTheme.mix(liquidTop, liquidBottom, normalizedY);
                    draw.rect(x + 1.0f, rowY, fillWidth,
                            Math.min(rowHeight + 0.25f, bottom - rowY), 0.0f,
                            UiTheme.alpha(liquid, 0.18f + normalizedY * 0.12f));
                }
            }
        }
    }

    private static float boundary(float x, float width, float ratio) {
        float value = Math.max(0.0f, Math.min(1.0f, ratio));
        return x + 1.0f + value * Math.max(0.0f, width - 2.0f);
    }
}
