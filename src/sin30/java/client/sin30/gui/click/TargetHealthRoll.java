package client.sin30.gui.click;

import java.util.Locale;

/** TargetHUD health digits use the same vertical roll timing as Scaffold's stock counter. */
final class TargetHealthRoll {
    private static final String SUFFIX = " HP";
    private Object session;
    private long lastNanos;
    private Frame frame;
    private float progress = 1.0f;

    record Frame(String value, String previous, float roll) {
        static Frame still(String value) { return new Frame(value, value, 1.0f); }

        void draw(UiDraw draw, float right, float centerY, UiFont font, int color) {
            float suffixWidth = font.width(SUFFIX);
            float currentWidth = font.width(value);
            float previousWidth = font.width(previous);
            float width = mix(previousWidth, currentWidth, roll);
            float x = right - suffixWidth - width;
            float travel = Math.max(14.0f, font.height() + 4.0f);
            try (var clip = draw.clip(x, centerY - font.height() * 0.5f - 3.0f,
                    width + suffixWidth, font.height() + 6.0f)) {
                digits(draw, value, previous, x, centerY, width, font, color, travel,
                        Float.parseFloat(value) >= Float.parseFloat(previous) ? -1 : 1, roll);
                draw.textMid(SUFFIX, x + width, centerY, font, color);
            }
        }
    }

    Frame sample(float health, Object nextSession, long now) {
        String value = format(health);
        if (frame == null || session != nextSession) {
            session = nextSession;
            lastNanos = now;
            progress = 1.0f;
            return frame = Frame.still(value);
        }
        float seconds = Math.max(0.0f, Math.min(0.05f, (now - lastNanos) / 1_000_000_000.0f));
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

    private static String format(float health) {
        return String.format(Locale.ROOT, "%.1f", Math.max(0.0f, health));
    }

    private static float mix(float from, float to, float amount) {
        return from + (to - from) * amount;
    }

    private static void digits(UiDraw draw, String current, String previous, float x, float y, float width,
                               UiFont font, int color, float travel, int direction, float roll) {
        int oldOffset = previous.length() - current.length();
        try (var clip = draw.clip(x, y - font.height() / 2.0f - 2.0f, width, font.height() + 4.0f)) {
            if (roll < 1.0f && oldOffset > 0) {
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
                if (roll < 1.0f && !digit.equals(old)) {
                    if (!old.isEmpty()) draw.textMid(old, x, y + direction * roll * travel, font, color);
                    draw.textMid(digit, x, y - direction * (1.0f - roll) * travel, font, color);
                } else {
                    draw.textMid(digit, x, y, font, color);
                }
                x += font.width(digit);
            }
        }
    }
}
