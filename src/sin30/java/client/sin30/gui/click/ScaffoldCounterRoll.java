package client.sin30.gui.click;

/** Shelf counter: changed digits roll vertically with a cubic ease-out. */
final class ScaffoldCounterRoll {
    record Frame(int hotbar, int total, int previousHotbar, int previousTotal, float roll) {
        static Frame still(ScaffoldCounterCard.Stock stock) {
            return new Frame(stock.hotbar(), stock.total(), stock.hotbar(), stock.total(), 1);
        }
        void draw(UiDraw draw, float x, float y, float available, UiFont font, int color) {
            String currentHotbar = Integer.toString(hotbar), oldHotbar = Integer.toString(previousHotbar);
            String currentTotal = Integer.toString(total), oldTotal = Integer.toString(previousTotal);
            float hotbarWidth = mix(font.width(oldHotbar), font.width(currentHotbar), roll);
            float totalWidth = mix(font.width(oldTotal), font.width(currentTotal), roll);
            float travel = Math.max(12, font.height() + 3);
            try (var clip = draw.clip(x, y - font.height() / 2 - 2, available, font.height() + 4)) {
                digits(draw, currentHotbar, oldHotbar, x, y, hotbarWidth, font, color, travel,
                        hotbar >= previousHotbar ? -1 : 1, roll);
                float totalX = x + hotbarWidth + font.width(" / ");
                draw.textMid(" / ", x + hotbarWidth, y, font, color);
                digits(draw, currentTotal, oldTotal, totalX, y, totalWidth, font, color, travel,
                        total >= previousTotal ? -1 : 1, roll);
                draw.textMid(" blocks", totalX + totalWidth, y, font, color);
            }
        }
    }
    private Object session;
    private long order, lastNanos;
    private Frame frame;
    private float progress = 1;

    Frame sample(ScaffoldCounterCard.Stock stock, Object nextSession, long nextOrder, long now) {
        if (frame == null || session != nextSession || order != nextOrder) {
            session = nextSession; order = nextOrder; lastNanos = now; progress = 1;
            return frame = Frame.still(stock);
        }
        float seconds = Math.max(0, Math.min(.05f, (now - lastNanos) / 1_000_000_000f));
        lastNanos = now;
        if (stock.hotbar() != frame.hotbar() || stock.total() != frame.total()) {
            frame = new Frame(stock.hotbar(), stock.total(), frame.hotbar(), frame.total(), 0);
            progress = 0;
        }
        progress = Math.min(1, progress + seconds * 8.5f);
        float eased = 1 - (float)Math.pow(1 - progress, 3);
        return frame = new Frame(frame.hotbar(), frame.total(), frame.previousHotbar(), frame.previousTotal(), eased);
    }
    void clear() { session = null; frame = null; progress = 1; lastNanos = 0; }
    private static float mix(float a, float b, float t) { return a + (b - a) * t; }
    private static void digits(UiDraw draw, String current, String previous, float x, float y, float width,
                               UiFont font, int color, float travel, int direction, float roll) {
        int oldOffset = previous.length() - current.length();
        try (var clip = draw.clip(x, y - font.height() / 2 - 2, width, font.height() + 4)) {
            if (roll < 1 && oldOffset > 0) {
                float oldX = x + width - font.width(previous);
                for (int index = 0; index < oldOffset; index++) {
                    String old = previous.substring(index, index + 1);
                    draw.textMid(old, oldX, y + direction * roll * travel, font, color);
                    oldX += font.width(old);
                }
            }
            x += width - font.width(current);
            for (int index = 0; index < current.length(); index++) {
                String digit = current.substring(index, index + 1);
                int oldIndex = index + oldOffset;
                String old = oldIndex >= 0 && oldIndex < previous.length()
                        ? previous.substring(oldIndex, oldIndex + 1) : "";
                if (roll < 1 && !digit.equals(old)) {
                    if (!old.isEmpty()) draw.textMid(old, x, y + direction * roll * travel, font, color);
                    draw.textMid(digit, x, y - direction * (1 - roll) * travel, font, color);
                } else draw.textMid(digit, x, y, font, color);
                x += font.width(digit);
            }
        }
    }
}
