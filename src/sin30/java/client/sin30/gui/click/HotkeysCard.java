package client.sin30.gui.click;

import client.sin30.Sin30Client;
import client.sin30.hud.HudLayout;
import client.sin30.hud.HudRenderer;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.Setting;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.render.Renderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Animated list of enabled modules that have a module key assigned.
 * The card intentionally reads the module manager every frame preparation so
 * changing a bind or a selected mode is reflected without reopening the HUD editor.
 */
public final class HotkeysCard {
    private static final float ICON_X = 13.0f;
    private static final float TEXT_X = 28.0f;
    private static final float MODE_GAP = 5.0f;
    private static final float KEY_GAP = 9.0f;
    private static final float KEY_RIGHT = 10.0f;
    private static final float ROW_HEIGHT = 24.0f;
    private static final float ROW_GAP = 3.0f;

    public record Entry(String moduleName, String modeName, String keyName, Category category, long order) { }
    public record Row(Entry entry, float y, float visibility) { }
    public record Frame(List<Row> rows, float width, float height, float visibility) { }

    private static final Map<Module, CardTransition<Entry>> transitions = new IdentityHashMap<>();
    private static Frame frame = new Frame(List.of(), 0.0f, 0.0f, 0.0f);

    private HotkeysCard() { }

    public static HudLayout.Size size() {
        Frame preview = previewFrame();
        return new HudLayout.Size(preview.width(), preview.height());
    }

    public static HudLayout.Size liveSize() {
        return new HudLayout.Size(Math.max(1.0f, frame.width()), Math.max(1.0f, frame.height()));
    }

    /** Rebuilds the active rows and advances their enter/exit transitions. */
    public static void prepare() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.player == null || minecraft.level == null
                || minecraft.options.renderDebug || Sin30Client.instance == null) {
            resetAnimation();
            return;
        }

        Map<Module, Entry> next = new IdentityHashMap<>();
        for (Module module : Sin30Client.instance.getModuleManager().getModules()) {
            if (!isHotkeyRow(module)) continue;
            next.put(module, new Entry(module.getName(), modeName(module), module.getBind().getName(),
                    module.getCategory(), module.getEnabledOrder()));
            transitions.computeIfAbsent(module, ignored -> new CardTransition<>());
        }

        var modules = Collections.newSetFromMap(new IdentityHashMap<Module, Boolean>());
        modules.addAll(next.keySet());
        modules.addAll(new ArrayList<>(transitions.keySet()));
        List<CardTransition.Frame<Entry>> active = new ArrayList<>();
        long now = System.nanoTime();
        for (Module module : modules) {
            CardTransition.Frame<Entry> sampled = transitions.get(module).sample(next.get(module), module, now);
            if (sampled != null && sampled.visibility() > 0.001f) active.add(sampled);
        }
        active.sort((a, b) -> {
            int byWidth = Float.compare(rowWidth(b.content()), rowWidth(a.content()));
            return byWidth != 0 ? byWidth : Long.compare(a.content().order(), b.content().order());
        });

        List<Row> rows = new ArrayList<>(active.size());
        float y = 0.0f;
        float width = 0.0f;
        float visibility = 0.0f;
        for (CardTransition.Frame<Entry> item : active) {
            float rowVisibility = Math.max(0.0f, Math.min(1.0f, item.visibility()));
            rows.add(new Row(item.content(), y, rowVisibility));
            y += (ROW_HEIGHT + ROW_GAP) * rowVisibility;
            width = Math.max(width, rowWidth(item.content()));
            visibility = Math.max(visibility, rowVisibility);
        }
        frame = new Frame(List.copyOf(rows), width, rows.isEmpty() ? 0.0f : y - ROW_GAP, visibility);
    }

    public static void resetAnimation() {
        transitions.values().forEach(CardTransition::clear);
        transitions.clear();
        frame = new Frame(List.of(), 0.0f, 0.0f, 0.0f);
    }

    public static Frame preview() {
        return previewFrame();
    }

    public static void render(GuiGraphics graphics, HudRenderer.Widget widget) {
        if (frame.rows().isEmpty() || frame.visibility() <= 0.001f) return;
        Renderer.render(graphics, canvas -> {
            var draw = new CanvasUiDraw();
            draw.begin(canvas, graphics, false);
            draw.preparePanels();
            draw(draw, widget, frame);
        });
    }

    static void draw(UiDraw draw, HudRenderer.Widget widget, Frame state) {
        if (state == null || state.visibility() <= 0.001f || state.width() <= 0.001f) return;
        var bounds = widget.bounds();
        try (var surface = draw.push()) {
            draw.translate(bounds.x(), bounds.y());
            draw.scale(bounds.scale());
            for (Row row : state.rows()) {
                float rowVisibility = row.visibility();
                if (rowVisibility <= 0.001f) continue;
                float rowWidth = rowWidth(row.entry());
                float rowX = state.width() - rowWidth;
                float rowHeight = ROW_HEIGHT * rowVisibility;
                try (var clip = draw.clip(rowX, row.y(), rowWidth, rowHeight); var scope = draw.push()) {
                    draw.translate(rowX + (1.0f - rowVisibility) * -14.0f,
                            row.y() + (rowHeight - ROW_HEIGHT) * .5f);
                    draw.opacity(rowVisibility);
                    draw.panel(0, 2, rowWidth, ROW_HEIGHT - 4, UiTheme.RADIUS, UiTheme.WINDOW, 1);
                    draw.outline(.5f, 2.5f, rowWidth - 1, ROW_HEIGHT - 5, UiTheme.RADIUS, .5f,
                            UiTheme.alpha(UiTheme.GROUP_BORDER, .6f));
                    draw.categoryIcon(row.entry().category(), ICON_X, ROW_HEIGHT * .5f, 13,
                            UiTheme.alpha(UiTheme.ACCENT, .95f));
                    drawModuleText(draw, row.entry());
                    float keyWidth = keyWidth(row.entry().keyName());
                    float keyX = rowWidth - KEY_RIGHT - keyWidth;
                    draw.rect(keyX, 4, keyWidth, ROW_HEIGHT - 8, UiTheme.FIELD_RADIUS,
                            UiTheme.alpha(UiTheme.FIELD, .58f));
                    draw.outline(keyX, 4, keyWidth, ROW_HEIGHT - 8, UiTheme.FIELD_RADIUS, .5f,
                            UiTheme.alpha(UiTheme.GROUP_BORDER, .48f));
                    draw.textCenter(row.entry().keyName(), keyX + keyWidth * .5f, ROW_HEIGHT * .5f,
                            UiTheme.small(), UiTheme.FIELD_TEXT_HOVER);
                }
            }
        }
    }

    static boolean isHotkeyRow(Module module) {
        if (module == null || !module.isEnabled() || module.getKey() <= 0 || module.isHidden()) return false;
        return !"clickgui".equalsIgnoreCase(module.getName())
                && !"hud".equalsIgnoreCase(module.getName());
    }

    private static String modeName(Module module) {
        ModeSetting first = null;
        for (Setting<?> setting : module.getSettings()) {
            if (!(setting instanceof ModeSetting mode) || mode.getValue() == null || mode.getValue().isBlank()) continue;
            if ("Mode".equalsIgnoreCase(mode.getName())) return mode.getValue();
            if (first == null) first = mode;
        }
        return first == null ? null : first.getValue();
    }

    private static float keyWidth(String keyName) {
        return Math.max(25.0f, Math.min(49.0f, UiTheme.small().width(keyName) + 12.0f));
    }

    private static float rowWidth(Entry entry) {
        float moduleWidth = UiTheme.label().width(entry.moduleName());
        float modeWidth = entry.modeName() == null || entry.modeName().isBlank()
                ? 0.0f : MODE_GAP + UiTheme.small().width(entry.modeName());
        return TEXT_X + moduleWidth + modeWidth + KEY_GAP + keyWidth(entry.keyName()) + KEY_RIGHT;
    }

    private static void drawModuleText(UiDraw draw, Entry entry) {
        String moduleName = entry.moduleName();
        String modeName = entry.modeName();
        boolean hasMode = modeName != null && !modeName.isBlank();
        float modulePixelWidth = UiTheme.label().width(moduleName);
        draw.textMid(moduleName, TEXT_X, ROW_HEIGHT * .5f, UiTheme.label(), UiTheme.LABEL);
        if (!hasMode) return;
        draw.textMid(modeName, TEXT_X + modulePixelWidth + MODE_GAP,
                ROW_HEIGHT * .5f + 1.0f, UiTheme.small(), UiTheme.MUTED);
    }

    private static Frame previewFrame() {
        List<Entry> entries = new ArrayList<>(List.of(
                new Entry("KillAura", "Single", "R", Category.COMBAT, 1),
                new Entry("Scaffold", "Telly Bridge", "G", Category.MOVEMENT, 2),
                new Entry("InvManager", "", "B", Category.PLAYER, 3)));
        entries.sort((a, b) -> Float.compare(rowWidth(b), rowWidth(a)));
        List<Row> rows = new ArrayList<>();
        float y = 0.0f, width = 0.0f;
        for (Entry entry : entries) {
            rows.add(new Row(entry, y, 1.0f));
            y += ROW_HEIGHT + ROW_GAP;
            width = Math.max(width, rowWidth(entry));
        }
        return new Frame(List.copyOf(rows), width, y - ROW_GAP, 1.0f);
    }
}
