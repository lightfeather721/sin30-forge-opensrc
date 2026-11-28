package client.sin30.gui.click;

import client.sin30.Sin30Client;
import client.sin30.manager.RuntimeConfig;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Named configuration menu. Existing files expose separate Load and Save
 * actions so a row never silently chooses which operation the user intended.
 */
final class UiConfigPopup extends UiPopup implements UiKeySink {
    static final float WIDTH = 286.0f;
    private static final float PAD = 8.0f;
    private static final float TITLE_H = 20.0f;
    private static final float ITEM_H = 24.0f;
    private static final float FIELD_H = 17.0f;
    private static final float ACTION_W = 38.0f;
    private static final float ACTION_GAP = 4.0f;
    private static final float DELETE_W = 14.0f;
    private static final float DELETE_GAP = 5.0f;
    private static final int MAX_ITEMS = 8;
    private final Sin30ClickGui gui;
    private final UiTextInput name = new UiTextInput(32);
    private List<String> configs = List.of();
    private boolean editing;
    private float scroll;

    UiConfigPopup(Object owner, Sin30ClickGui gui) {
        super(owner);
        this.gui = gui;
        w = WIDTH;
        name.onSubmit(this::saveNew).onCancel(() -> {
            editing = false;
            gui.focus(null);
        });
        refresh();
    }

    private Path directory() {
        return RuntimeConfig.savedDirectory();
    }

    private RuntimeConfig manager() {
        return Sin30Client.instance == null ? null : Sin30Client.instance.getConfigManager();
    }

    private void refresh() {
        List<String> names = new ArrayList<>();
        try {
            Files.createDirectories(directory());
            try (var stream = Files.list(directory())) {
                stream.filter(Files::isRegularFile)
                        .map(path -> path.getFileName().toString())
                        .filter(file -> file.toLowerCase(Locale.ROOT).endsWith(".json"))
                        .sorted(String.CASE_INSENSITIVE_ORDER)
                        .forEach(names::add);
            }
        } catch (IOException ignored) {
        }
        configs = names;
        int visible = Math.max(1, Math.min(MAX_ITEMS, configs.size()));
        h = PAD + TITLE_H + visible * ITEM_H + 6.0f + FIELD_H + PAD;
        float max = Math.max(0.0f, configs.size() * ITEM_H - MAX_ITEMS * ITEM_H);
        scroll = Math.max(0.0f, Math.min(max, scroll));
    }

    private float listY() {
        return y + PAD + TITLE_H;
    }

    private float fieldY() {
        return listY() + Math.max(1, Math.min(MAX_ITEMS, configs.size())) * ITEM_H + 6.0f;
    }

    private float deleteX() {
        return x + w - PAD - DELETE_W;
    }

    private float saveX() {
        return deleteX() - DELETE_GAP - ACTION_W;
    }

    private float loadX() {
        return saveX() - ACTION_GAP - ACTION_W;
    }

    private boolean insideRowAction(double mx, double my, float rowY, float actionX) {
        return UiContext.inside(mx, my, actionX, rowY + 3.0f, ACTION_W, ITEM_H - 6.0f);
    }

    @Override
    protected void draw(UiContext ctx, float alpha) {
        UiFont font = UiTheme.small();
        ctx.draw.textMid(ClickGuiLanguage.text("Configs"), x + PAD, y + PAD + TITLE_H * 0.5f - 2.0f,
                UiTheme.title(), UiTheme.alpha(UiTheme.TITLE, alpha));
        boolean folderHover = ctx.mouseX >= x + w - PAD - 12 && ctx.mouseX <= x + w - PAD
                && ctx.mouseY >= y + PAD && ctx.mouseY <= y + PAD + 14;
        ctx.draw.icon(UiTheme.I_FOLDER, x + w - PAD - 6.0f, y + PAD + TITLE_H * 0.5f - 2.0f,
                9.5f, UiTheme.alpha(folderHover ? UiTheme.ICON_HOVER : UiTheme.ICON, alpha));

        float ly = listY();
        int visible = Math.max(1, Math.min(MAX_ITEMS, configs.size()));
        if (configs.isEmpty()) {
            ctx.draw.textMid(ClickGuiLanguage.text("No saved configs"), x + PAD, ly + ITEM_H * 0.5f,
                    font, UiTheme.alpha(UiTheme.MUTED, alpha));
        }
        try (var clip = ctx.draw.clip(x, ly, w, visible * ITEM_H)) {
            for (int i = 0; i < configs.size(); i++) {
                float iy = ly + i * ITEM_H - scroll;
                boolean hovered = ctx.mouseX >= x && ctx.mouseX <= x + w
                        && ctx.mouseY >= iy && ctx.mouseY < iy + ITEM_H;
                if (hovered) {
                    ctx.draw.rect(x + 3.0f, iy + 1.0f, w - 6.0f, ITEM_H - 2.0f,
                            3.0f, UiTheme.alpha(UiTheme.FIELD_HOVER, alpha));
                }
                String label = configs.get(i).replaceFirst("(?i)\\.json$", "");
                float labelW = loadX() - x - PAD - ACTION_GAP;
                ctx.draw.textMid(UiTheme.fit(label, font, labelW), x + PAD,
                        iy + ITEM_H * 0.5f, font,
                        UiTheme.alpha(hovered ? UiTheme.LABEL_HOVER : UiTheme.FIELD_TEXT_HOVER, alpha));
                drawAction(ctx, ClickGuiLanguage.text("Load"), loadX(), iy,
                        hovered && insideRowAction(ctx.mouseX, ctx.mouseY, iy, loadX()), alpha);
                drawAction(ctx, ClickGuiLanguage.text("Save"), saveX(), iy,
                        hovered && insideRowAction(ctx.mouseX, ctx.mouseY, iy, saveX()), alpha);
                boolean deleteHover = hovered && UiContext.inside(ctx.mouseX, ctx.mouseY,
                        deleteX(), iy + 3.0f, DELETE_W, ITEM_H - 6.0f);
                ctx.draw.icon(UiTheme.I_CLOSE, deleteX() + DELETE_W * 0.5f, iy + ITEM_H * 0.5f,
                        8.0f, UiTheme.alpha(deleteHover ? UiTheme.ACCENT
                                : hovered ? UiTheme.ICON : 0x00000000, alpha));
            }
        }

        float fy = fieldY();
        float fw = w - PAD * 2 - 20.0f;
        ctx.draw.rect(x + PAD, fy, fw, FIELD_H, UiTheme.FIELD_RADIUS,
                UiTheme.alpha(editing ? UiTheme.FIELD_HOVER : UiTheme.FIELD, alpha));
        name.render(ctx.draw, x + PAD + 6.0f, fy + FIELD_H * 0.5f, fw - 12.0f, font,
                UiTheme.alpha(UiTheme.LABEL, alpha), editing, ClickGuiLanguage.text("New config name"), UiTheme.alpha(UiTheme.MUTED, alpha));
        boolean plusHover = ctx.mouseX >= x + w - PAD - 16 && ctx.mouseX <= x + w - PAD
                && ctx.mouseY >= fy && ctx.mouseY <= fy + FIELD_H;
        ctx.draw.rect(x + w - PAD - 16.0f, fy, 16.0f, FIELD_H, UiTheme.FIELD_RADIUS,
                UiTheme.alpha(plusHover ? UiTheme.ACCENT : UiTheme.FIELD, alpha));
        ctx.draw.icon(UiTheme.I_PLUS, x + w - PAD - 8.0f, fy + FIELD_H * 0.5f, 9.5f,
                UiTheme.alpha(plusHover ? 0xFFFFFFFF : UiTheme.ICON_HOVER, alpha));
    }

    private void drawAction(UiContext ctx, String label, float ax, float rowY, boolean hovered, float alpha) {
        ctx.draw.rect(ax, rowY + 3.0f, ACTION_W, ITEM_H - 6.0f, UiTheme.FIELD_RADIUS,
                UiTheme.alpha(hovered ? UiTheme.FIELD_HOVER : UiTheme.FIELD, alpha));
        ctx.draw.textCenter(label, ax + ACTION_W * 0.5f, rowY + ITEM_H * 0.5f,
                UiTheme.small(), UiTheme.alpha(hovered ? UiTheme.LABEL_HOVER : UiTheme.FIELD_TEXT_HOVER, alpha));
    }

    @Override
    boolean mouseClicked(UiContext ctx, double mx, double my, int button) {
        if (button != 0) return true;
        if (UiContext.inside(mx, my, x + w - PAD - 12, y + PAD, 12, 14)) {
            try {
                RuntimeConfig.openSavedDirectory();
            } catch (IOException | RuntimeException ignored) {
                gui.toast(ClickGuiLanguage.text("Failed to open") + " " + directory());
            }
            return true;
        }
        float fy = fieldY();
        if (UiContext.inside(mx, my, x + w - PAD - 16, fy, 16, FIELD_H)) {
            saveNew(name.text());
            return true;
        }
        if (UiContext.inside(mx, my, x + PAD, fy, w - PAD * 2 - 20, FIELD_H)) {
            editing = true;
            name.focused();
            gui.focus(this);
            return true;
        }

        float ly = listY();
        for (int i = 0; i < configs.size(); i++) {
            float iy = ly + i * ITEM_H - scroll;
            if (!UiContext.inside(mx, my, x, iy, w, ITEM_H)
                    || iy < ly - 1 || iy > ly + MAX_ITEMS * ITEM_H) continue;
            String file = configs.get(i);
            if (insideRowAction(mx, my, iy, loadX())) {
                if (load(file)) {
                    gui.toast(ClickGuiLanguage.text("Loaded") + " " + displayName(file));
                    close();
                } else {
                    gui.toast(ClickGuiLanguage.text("Invalid config"));
                }
            } else if (insideRowAction(mx, my, iy, saveX())) {
                if (saveExisting(file)) gui.toast(ClickGuiLanguage.text("Saved") + " " + displayName(file));
                else gui.toast(ClickGuiLanguage.text("Failed to save config"));
            } else if (UiContext.inside(mx, my, deleteX(), iy + 3.0f, DELETE_W, ITEM_H - 6.0f)) {
                try {
                    Files.deleteIfExists(directory().resolve(file));
                    gui.toast(ClickGuiLanguage.text("Deleted") + " " + displayName(file));
                    refresh();
                } catch (IOException ignored) {
                    gui.toast(ClickGuiLanguage.text("Failed to delete config"));
                }
            }
            return true;
        }
        return true;
    }

    private boolean load(String file) {
        RuntimeConfig runtime = manager();
        if (runtime == null) return false;
        try {
            runtime.apply(JsonParser.parseString(Files.readString(directory().resolve(file), StandardCharsets.UTF_8))
                    .getAsJsonObject());
            // Loading a profile becomes the new live state as well, so the normal
            // shutdown/periodic save path cannot immediately restore the old state.
            runtime.saveAll();
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private boolean saveExisting(String file) {
        RuntimeConfig runtime = manager();
        if (runtime == null) return false;
        try {
            Files.createDirectories(directory());
            Path target = directory().resolve(file).normalize();
            if (!target.getParent().equals(directory())) return false;
            Files.writeString(target, new GsonBuilder().setPrettyPrinting().create().toJson(runtime.snapshot()),
                    StandardCharsets.UTF_8);
            refresh();
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private void saveNew(String raw) {
        String clean = raw == null ? "" : raw.trim().replaceAll("[^\\p{L}\\p{N}_\\-. ]", "");
        if (clean.isEmpty()) return;
        if (!clean.toLowerCase(Locale.ROOT).endsWith(".json")) clean += ".json";
        if (saveNamedFile(clean)) {
            gui.toast(ClickGuiLanguage.text("Saved") + " " + displayName(clean));
            name.set("");
            editing = false;
            gui.focus(null);
            refresh();
        }
    }

    private boolean saveNamedFile(String fileName) {
        RuntimeConfig runtime = manager();
        if (runtime == null) return false;
        try {
            Files.createDirectories(directory());
            Path target = directory().resolve(fileName).normalize();
            if (!target.getParent().equals(directory())) return false;
            Files.writeString(target, new GsonBuilder().setPrettyPrinting().create().toJson(runtime.snapshot()),
                    StandardCharsets.UTF_8);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static String displayName(String file) {
        return file.replaceFirst("(?i)\\.json$", "");
    }

    @Override
    boolean mouseScrolled(UiContext ctx, double mx, double my, double amount) {
        if (!contains(mx, my)) return false;
        float max = Math.max(0.0f, configs.size() * ITEM_H - MAX_ITEMS * ITEM_H);
        scroll = Math.max(0.0f, Math.min(max, scroll - (float) amount * ITEM_H));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int modifiers) {
        return editing && name.keyPressed(key, modifiers);
    }

    @Override
    public boolean charTyped(char character) {
        return editing && name.charTyped(character);
    }

    @Override
    public void focusLost() {
        editing = false;
    }

    @Override
    protected void onClose() {
        if (editing) gui.focus(null);
    }
}
