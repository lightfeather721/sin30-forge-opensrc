package client.sin30.manager;

import client.sin30.Sin30Client;
import client.sin30.gui.click.Sin30ClickGui;
import client.sin30.modules.Module;
import client.sin30.modules.impl.render.ClickGui;
import client.sin30.modules.impl.render.Hud;
import client.sin30.modules.impl.render.TargetHUD;
import client.sin30.gui.click.HotkeysCard;
import client.sin30.gui.click.ModuleStatusPanel;
import client.sin30.gui.click.TargetHudCard;
import client.sin30.patch.GameRendererPatch;
import client.sin30.utils.render.RenderUtil;
import client.sin30.modules.impl.combat.KillAura;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.awt.Desktop;
import java.util.Locale;

public final class RuntimeConfig {
    public record ClickGuiState(String category, String selectedModule,
                                int listScroll, int settingsScroll) {
        public static ClickGuiState defaults() { return new ClickGuiState("RENDER", "clickgui", 0, 0); }
    }
    private final ModuleManager modules;
    private JsonObject defaults;
    private ClickGuiState clickGuiState = ClickGuiState.defaults();
    public RuntimeConfig(ModuleManager modules) { this.modules = modules; }
    public Path path() { return Path.of(Sin30Client.configDir, "modules.json"); }
    public static Path savedDirectory() { return Path.of(Sin30Client.configDir, "configs"); }

    public static void openSavedDirectory() throws IOException {
        Path directory = savedDirectory().toAbsolutePath().normalize();
        Files.createDirectories(directory);

        // Minecraft's JVM can report Desktop as unsupported even on Windows.
        // Explorer accepts the directory as one argument, so paths containing
        // spaces (the normal workspace layout) remain intact.
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            new ProcessBuilder("explorer.exe", directory.toString()).start();
            return;
        }

        if (Desktop.isDesktopSupported()
                && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open(directory.toFile());
            return;
        }
        throw new IOException("Opening folders is unavailable: " + directory);
    }

    /** Capture once after source defaults are enabled and before loading any user profile. */
    public void captureDefaults() {
        if (defaults != null) throw new IllegalStateException("Defaults already captured");
        if (modules.getModules().isEmpty()) throw new IllegalStateException("Modules not initialized");
        defaults = snapshot().deepCopy();
    }

    public void resetCurrent() {
        requireDefaults();
        modules.getModules().stream().filter(Hud.class::isInstance).map(Hud.class::cast)
                .forEach(hud -> hud.layout().reset());
        apply(defaults.deepCopy());
        for (Module module : modules.getModules()) {
            if (module.getName().equalsIgnoreCase("clickgui") || module.getName().equals("Reconnect")) {
                module.setEnabled(false);
            }
        }
        modules.getModules().stream().filter(TargetHUD.class::isInstance).map(TargetHUD.class::cast)
                .forEach(TargetHUD::resetRuntimeState);
        TargetHudCard.resetAnimation();
        ModuleStatusPanel.resetAnimation();
        HotkeysCard.resetAnimation();
        GameRendererPatch.resetHudFrameGate();
        // RenderUtil owns GL-backed state and is initialized after Minecraft's
        // render target exists; config unit tests reset modules before that point.
        if (Sin30Client.isReady()) RenderUtil.resetFrameState();
        Sin30ClickGui.resetLayout();
        saveAll();
    }

    /** Reset settings without changing the module's bind or enabled state. */
    public void resetModule(String name) {
        requireDefaults();
        Module module = modules.getModule(name);
        JsonObject values = defaults.getAsJsonObject("modules").getAsJsonObject(module.getName())
                .getAsJsonObject("settings").deepCopy();
        for (var setting : module.getSettings()) {
            if (values.has(setting.getName())) setting.load(values.get(setting.getName()));
        }
        saveAll();
    }

    private void requireDefaults() {
        if (defaults == null) throw new IllegalStateException("Source defaults have not been captured");
    }
    public JsonObject snapshot() {
        JsonObject root = new JsonObject();
        // Version 4 makes the profile contract explicit: every module entry
        // carries its enabled state, binding (0 means None), and settings, while
        // clickGui carries the selected palette and layout state.
        root.addProperty("version", 4);
        JsonObject entries = new JsonObject();
        for (Module module : modules.getModules()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("enabled", module.isEnabled() && !module.getName().equals("Reconnect")
                    && !module.getName().equalsIgnoreCase("clickgui"));
            entry.addProperty("key", module.getKey());
            JsonObject values = new JsonObject();
            module.getSettings().forEach(setting -> setting.save(values));
            entry.add("settings", values);
            entries.add(module.getName(), entry);
        }
        root.add("modules", entries);
        ClickGuiState state = clickGuiState == null ? ClickGuiState.defaults() : clickGuiState;
        JsonObject gui = new JsonObject();
        gui.addProperty("category", state.category());
        gui.addProperty("selectedModule", state.selectedModule());
        gui.addProperty("listScroll", state.listScroll());
        gui.addProperty("settingsScroll", state.settingsScroll());
        gui.addProperty("lightMode", Sin30ClickGui.isLightMode());
        root.add("clickGui", gui);
        modules.getModules().stream().filter(Hud.class::isInstance).map(Hud.class::cast)
                .findFirst().ifPresent(hud -> root.add("hud", hud.layout().snapshot()));
        return root;
    }

    public ClickGuiState getClickGuiState() { return clickGuiState == null ? ClickGuiState.defaults() : clickGuiState; }

    public void setClickGuiState(ClickGuiState state) {
        if (state != null) clickGuiState = state;
    }
    public synchronized void saveAll() {
        Path target = path(), temporary = target.resolveSibling("modules.json.tmp");
        try {
            Files.createDirectories(target.getParent());
            Files.writeString(temporary, new GsonBuilder().setPrettyPrinting().create().toJson(snapshot()), StandardCharsets.UTF_8);
            try { Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (java.nio.file.AtomicMoveNotSupportedException e) { Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING); }
        } catch (IOException e) { Sin30Client.logger.error("Failed to save sin30 settings: {}", target, e); }
    }
    public void loadAll() {
        if (!Files.isRegularFile(path())) return;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(path(), StandardCharsets.UTF_8)).getAsJsonObject();
            apply(root);
        } catch (IOException | RuntimeException e) { Sin30Client.logger.error("Failed to load sin30 settings: {}", path(), e); }
    }
    public void apply(JsonObject root) {
        if (root.has("hud") && root.get("hud").isJsonObject()) {
            modules.getModules().stream().filter(Hud.class::isInstance).map(Hud.class::cast)
                    .findFirst().ifPresent(hud -> hud.layout().apply(root.getAsJsonObject("hud")));
        }
        int configVersion = integer(root, "version", 1);
        boolean migrateLegacyClickGuiKey = configVersion < 2;
        if (root.has("clickGui") && root.get("clickGui").isJsonObject()) {
            JsonObject gui = root.getAsJsonObject("clickGui");
            if (gui.has("lightMode") && gui.get("lightMode").isJsonPrimitive()
                    && gui.getAsJsonPrimitive("lightMode").isBoolean()) {
                Sin30ClickGui.setLightMode(gui.get("lightMode").getAsBoolean());
            }
            clickGuiState = new ClickGuiState(
                    gui.has("category") ? gui.get("category").getAsString() : "RENDER",
                    gui.has("selectedModule") ? gui.get("selectedModule").getAsString() : "",
                    integer(gui, "listScroll", 0), integer(gui, "settingsScroll", 0));
        }
        if (!root.has("modules") || !root.get("modules").isJsonObject()) return;
        JsonObject entries = root.getAsJsonObject("modules");
        // Load every setting before enabling modules with cross-module dependencies.
        for (Module module : modules.getModules()) {
            if (!entries.has(module.getName()) || !entries.get(module.getName()).isJsonObject()) continue;
            JsonObject entry = entries.getAsJsonObject(module.getName());
            if (entry.has("key")) {
                try {
                    int key = entry.get("key").getAsInt();
                    // Version 1 rejected 344 and consequently persisted the default RShift
                    // binding as 0. Restore that broken legacy value once, then preserve every
                    // valid key, including a user-selected RShift binding.
                    if (migrateLegacyClickGuiKey && module instanceof ClickGui && key == 0) {
                        key = ClickGui.OPEN_KEY;
                    }
                    // Older profiles used -1 for None; normalize it to the
                    // runtime's canonical None value (0). Invalid values are
                    // cleared instead of leaving the previous session's key in
                    // memory.
                    module.setKey(key == -1 || (key >= 0 && key <= 348) ? Math.max(0, key) : 0);
                } catch (RuntimeException e) {
                    module.setKey(0);
                    Sin30Client.logger.warn("Invalid key for {}; cleared binding", module.getName());
                }
            }
            if (entry.has("settings") && entry.get("settings").isJsonObject()) {
                JsonObject values = entry.getAsJsonObject("settings");
                if (module instanceof client.sin30.modules.impl.render.ScoreBoard
                        && !values.has("Replace") && values.has("Replace IP with sin30°")) {
                    values = values.deepCopy();
                    values.add("Replace", values.get("Replace IP with sin30°"));
                }
                if (module instanceof KillAura aura && !values.has("Target")) {
                    var selected = new java.util.ArrayList<>(aura.targets.getValue());
                    for (String option : aura.targets.getOptions()) {
                        var legacy = values.get("Attack " + option);
                        if (legacy != null && legacy.isJsonPrimitive() && legacy.getAsJsonPrimitive().isBoolean()) {
                            selected.remove(option);
                            if (legacy.getAsBoolean()) selected.add(option);
                        }
                    }
                    aura.targets.setValue(selected);
                }
                for (var setting : module.getSettings()) {
                    if (!values.has(setting.getName())) continue;
                    try { setting.load(values.get(setting.getName())); }
                    catch (RuntimeException e) { Sin30Client.logger.warn("Invalid setting {}.{}", module.getName(), setting.getName()); }
                }
            }
        }
        for (Module module : modules.getModules()) {
            if (module.getName().equals("Reconnect") || module.getName().equalsIgnoreCase("clickgui")
                    || !entries.has(module.getName())) continue;
            try {
                JsonObject entry = entries.getAsJsonObject(module.getName());
                if (entry.has("enabled")) module.setEnabled(entry.get("enabled").getAsBoolean());
            } catch (RuntimeException e) { Sin30Client.logger.error("Failed to restore {}", module.getName(), e); }
        }
    }

    private static int integer(JsonObject object, String name, int fallback) {
        try { return object.has(name) ? Math.max(0, object.get(name).getAsInt()) : fallback; }
        catch (RuntimeException ignored) { return fallback; }
    }
}
