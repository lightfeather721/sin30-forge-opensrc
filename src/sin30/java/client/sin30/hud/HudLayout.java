package client.sin30.hud;

import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import java.util.Locale;
import java.util.Arrays;
import java.util.List;

/** Shared screen coordinates for the game HUD and its editor. Positions survive GUI resizing. */
public final class HudLayout {
    public enum Type {
        WATERMARK("Watermark"), ICON_WATERMARK("Icon Watermark"), NOTIFICATIONS("Notifications"), SCAFFOLD_COUNTER("Module Status"), SCOREBOARD("Scoreboard"), PLAYTIME("Playtime"), HOTKEYS("Hotkeys"), TARGET_HUD("Target HUD"), MAP("Map HUD"), POTION_EFFECTS("Potion Effects");
        public final String label;
        Type(String label) { this.label = label; }
        String key() { return name().toLowerCase(Locale.ROOT); }
    }
    public record Size(float width, float height) { }
    public record Bounds(float x, float y, float width, float height, float scale) {
        public boolean contains(double px, double py) {
            return px >= x && py >= y && px <= x + width && py <= y + height;
        }
    }
    public static final float MIN_SCALE = .5f, MAX_SCALE = 3;
    public static final class Entry {
        private boolean visible = true;
        private float x = Float.NaN, y = Float.NaN, scale = 1;
        public boolean visible() { return visible; }
        public float scale() { return scale; }
    }
    private final Map<Type, Entry> entries = new HashMap<>();

    public HudLayout() { reset(); }
    public void reset() {
        for (Type type : Type.values()) {
            Entry entry = new Entry();
            entries.put(type, entry);
        }
    }
    public static List<Type> editableTypes() {
        return Arrays.stream(Type.values()).toList();
    }
    public Entry entry(Type type) { return entries.get(type); }
    public void show(Type type) { entry(type).visible = true; }
    public void remove(Type type) { entry(type).visible = false; }

    public Bounds bounds(Type type, Size size, int screenW, int screenH) {
        Entry entry = entry(type);
        float scale = Math.min(entry.scale, Math.min(screenW / size.width, screenH / size.height));
        scale = Math.max(.001f, scale);
        float w = size.width * scale, h = size.height * scale;
        float availableW = Math.max(0, screenW - w), availableH = Math.max(0, screenH - h);
        // Status rows grow below one anchor; dismissing a row must not move the whole stack down.
        float anchorH = type == Type.SCAFFOLD_COUNTER ? Math.max(0, screenH - 44 * scale)
                : type == Type.POTION_EFFECTS ? Math.max(0, screenH - 57 * scale) : availableH;
        float x = Float.isFinite(entry.x) ? entry.x * availableW : type == Type.POTION_EFFECTS ? 8 : type == Type.PLAYTIME || type == Type.HOTKEYS ? availableW - 8 : type == Type.SCOREBOARD ? 8 : type == Type.MAP ? availableW - 8 : type == Type.WATERMARK || type == Type.ICON_WATERMARK ? 6 : type == Type.TARGET_HUD ? (availableW - w) / 2 : availableW / 2;
        float y = Float.isFinite(entry.y) ? entry.y * anchorH : type == Type.SCOREBOARD ? 80 : type == Type.WATERMARK ? 6 : type == Type.ICON_WATERMARK ? 34
                : type == Type.POTION_EFFECTS ? 160 : type == Type.PLAYTIME ? 6 : type == Type.HOTKEYS ? 84 : type == Type.SCAFFOLD_COUNTER ? Math.min(screenH / 2f + 12, screenH - 44 * scale - 50) : type == Type.TARGET_HUD ? screenH / 2f - h / 2f : type == Type.MAP ? availableH - 8 : screenH - (size.height + 50) * scale;
        return new Bounds(clamp(x, 0, availableW), clamp(y, 0, availableH), w, h, scale);
    }
    public void move(Type type, Size size, int screenW, int screenH, float x, float y) {
        if (!Float.isFinite(x) || !Float.isFinite(y)) return;
        Bounds bounds = bounds(type, size, screenW, screenH);
        Entry entry = entry(type);
        float availableW = Math.max(0, screenW - bounds.width), availableH = Math.max(0, screenH - bounds.height);
        if (type == Type.SCAFFOLD_COUNTER) availableH = Math.max(0, screenH - 44 * bounds.scale);
        if (type == Type.POTION_EFFECTS) availableH = Math.max(0, screenH - 57 * bounds.scale);
        entry.x = availableW == 0 ? 0 : clamp(x / availableW, 0, 1);
        entry.y = availableH == 0 ? 0 : clamp(y / availableH, 0, 1);
    }
    public void add(Type type, Size size, int screenW, int screenH, float x, float y) {
        entry(type).visible = true;
        move(type, size, screenW, screenH, x, y);
    }
    public void resize(Type type, Size size, int screenW, int screenH, float scale) {
        if (!Float.isFinite(scale)) return;
        Bounds before = bounds(type, size, screenW, screenH);
        entry(type).scale = clamp(Math.round(scale * 20) / 20f, MIN_SCALE, MAX_SCALE);
        Bounds after = bounds(type, size, screenW, screenH);
        move(type, size, screenW, screenH, before.x + (before.width - after.width) / 2,
                before.y + (before.height - after.height) / 2);
    }
    public JsonObject snapshot() {
        JsonObject result = new JsonObject();
        for (Type type : Type.values()) {
            Entry entry = entry(type);
            JsonObject value = new JsonObject();
            value.addProperty("visible", entry.visible);
            value.addProperty("scale", entry.scale);
            if (Float.isFinite(entry.x)) value.addProperty("x", entry.x);
            if (Float.isFinite(entry.y)) value.addProperty("y", entry.y);
            result.add(type.key(), value);
        }
        return result;
    }
    public void apply(JsonObject json) {
        for (Type type : Type.values()) {
            if (!json.has(type.key()) || !json.get(type.key()).isJsonObject()) continue;
            JsonObject value = json.getAsJsonObject(type.key());
            Entry entry = entry(type);
            try { if (value.has("visible")) entry.visible = value.get("visible").getAsBoolean(); }
            catch (RuntimeException ignored) { }
            entry.scale = read(value, "scale", entry.scale, MIN_SCALE, MAX_SCALE);
            entry.x = read(value, "x", entry.x, 0, 1);
            entry.y = read(value, "y", entry.y, 0, 1);
        }
    }
    private static float read(JsonObject json, String key, float fallback, float min, float max) {
        try {
            float value = json.has(key) ? json.get(key).getAsFloat() : fallback;
            return Float.isFinite(value) ? clamp(value, min, max) : fallback;
        } catch (RuntimeException ignored) { return fallback; }
    }
    private static float clamp(float value, float min, float max) { return Math.max(min, Math.min(max, value)); }
}
