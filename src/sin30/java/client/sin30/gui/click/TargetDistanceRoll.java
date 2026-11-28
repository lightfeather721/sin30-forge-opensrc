package client.sin30.gui.click;

import java.util.Locale;

/** Distance readout with a compact vertical roll for its changing numeric value. */
final class TargetDistanceRoll {
    private static final String LABEL = "Distance ";
    private static final String SHORT_LABEL = "Dist ";
    private Object session;
    private long lastNanos;
    private Frame frame;
    private float progress = 1.0f;

    record Frame(String value, String previous, float roll) {
        void draw(UiDraw draw, float x, float centerY, UiFont font, int color, float maxWidth) {
            String label = font.width(LABEL) + font.width(value) <= maxWidth ? LABEL : SHORT_LABEL;
            float labelWidth = font.width(label);
            float numberWidth = Math.max(font.width(value), font.width(previous));
            float available = Math.max(1.0f, maxWidth - labelWidth);
            if (numberWidth > available) {
                numberWidth = available;
            }
            draw.textMid(label, x, centerY, font, color);
            float numberX = x + labelWidth;
            float travel = Math.max(12.0f, font.height() + 3.0f);
            int direction = numeric(value) >= numeric(previous) ? -1 : 1;
            try (var clip = draw.clip(numberX, centerY - font.height() * 0.5f - 3.0f,
                    numberWidth, font.height() + 6.0f)) {
                drawDigits(draw, value, previous, numberX, centerY, numberWidth,
                        font, color, travel, direction, roll);
            }
            draw.textMid("m", numberX + numberWidth + 2.0f, centerY, font, color);
        }

        private static float numeric(String value) {
            try {
                return Float.parseFloat(value);
            } catch (NumberFormatException ignored) {
                return 0.0f;
            }
        }
    }

    private static void drawDigits(UiDraw draw, String current, String previous, float x, float y,
                                   float width, UiFont font, int color, float travel,
                                   int direction, float roll) {
        int oldOffset = previous.length() - current.length();
        x += width - font.width(current);
        for (int index = 0; index < current.length(); index++) {
            String digit = current.substring(index, index + 1);
            int oldIndex = index + oldOffset;
            String old = oldIndex >= 0 && oldIndex < previous.length()
                    ? previous.substring(oldIndex, oldIndex + 1) : "";
            if (roll < 1.0f && !digit.equals(old)) {
                if (!old.isEmpty()) {
                    draw.textMid(old, x, y + direction * roll * travel, font, color);
                }
                draw.textMid(digit, x, y - direction * (1.0f - roll) * travel, font, color);
            } else {
                draw.textMid(digit, x, y, font, color);
            }
            x += font.width(digit);
        }
    }

    Frame sample(float distance, Object nextSession, long now) {
        String value = format(distance);
        if (frame == null || session != nextSession) {
            session = nextSession;
            lastNanos = now;
            progress = 1.0f;
            return frame = new Frame(value, value, 1.0f);
        }
        float seconds = Math.max(0.0f, Math.min(0.05f,
                (now - lastNanos) / 1_000_000_000.0f));
        lastNanos = now;
        if (!value.equals(frame.value())) {
            frame = new Frame(value, frame.value(), 0.0f);
            progress = 0.0f;
        }
        progress = Math.min(1.0f, progress + seconds * 8.5f);
        float eased = 1.0f - (float) Math.pow(1.0f - progress, 3.0f);
        return frame = new Frame(frame.value(), frame.previous(), eased);
    }

    void clear() {
        session = null;
        frame = null;
        progress = 1.0f;
        lastNanos = 0L;
    }

    private static String format(float distance) {
        return String.format(Locale.ROOT, "%.1f", Math.max(0.0f, distance));
    }
}
