package client.sin30.manager;

import client.sin30.ClientBase;
import client.sin30.Sin30Client;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.DisconnectEvent;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import net.minecraft.client.Minecraft;

/** Account totals are independent of HUD visibility, world changes and selected configs. */
public final class PlaytimeTracker extends ClientBase {
    private final Map<UUID, Long> totals = new HashMap<>();
    private final Path path;
    private final LongSupplier clock;
    private UUID account;
    private boolean playing, dirty;
    private long lastUpdate;

    public PlaytimeTracker() {
        this(Path.of(Sin30Client.configDir, "playtime.json"), () -> System.nanoTime() / 1_000_000L);
    }
    PlaytimeTracker(Path path, LongSupplier clock) {
        this.path = path; this.clock = clock; lastUpdate = clock.getAsLong();
        load();
    }
    public void update(Minecraft minecraft) {
        var user = minecraft == null ? null : minecraft.getUser();
        update(user == null ? null : user.getProfileId(), minecraft != null && minecraft.player != null
                && minecraft.level != null && !minecraft.isPaused());
    }
    synchronized void update(UUID nextAccount, boolean active) {
        settle();
        boolean stopped = playing && (!active || !java.util.Objects.equals(account, nextAccount));
        account = nextAccount;
        playing = active && account != null;
        if (stopped) save();
    }
    private void settle() {
        long now = clock.getAsLong();
        long elapsed = Math.max(0, now - lastUpdate);
        lastUpdate = now;
        if (!playing || account == null || elapsed == 0) return;
        long previous = totals.getOrDefault(account, 0L);
        totals.put(account, previous + Math.min(elapsed, Long.MAX_VALUE - previous));
        dirty = true;
    }
    public synchronized long currentMillis() {
        settle();
        return account == null ? 0 : totals.getOrDefault(account, 0L);
    }
    @EventTarget public synchronized void onDisconnect(DisconnectEvent event) {
        settle(); playing = false; save();
    }
    public synchronized void save() {
        settle();
        if (!dirty) return;
        JsonObject root = new JsonObject(), accounts = new JsonObject();
        root.addProperty("version", 1);
        totals.forEach((id, millis) -> accounts.addProperty(id.toString(), millis));
        root.add("accounts", accounts);
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(temporary, new GsonBuilder().setPrettyPrinting().create().toJson(root), StandardCharsets.UTF_8);
            try { Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (java.nio.file.AtomicMoveNotSupportedException exception) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
            dirty = false;
        } catch (IOException exception) { logger.warn("Failed to save account playtime: {}", path, exception); }
    }
    private void load() {
        if (!Files.isRegularFile(path)) return;
        try {
            var accounts = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonObject("accounts");
            if (accounts == null) return;
            for (var entry : accounts.entrySet()) {
                try {
                    long millis = entry.getValue().getAsLong();
                    if (millis >= 0) totals.put(UUID.fromString(entry.getKey()), millis);
                } catch (RuntimeException ignored) { }
            }
        } catch (IOException | RuntimeException exception) { logger.warn("Failed to load account playtime: {}", path, exception); }
    }
    public static String formatDuration(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }
}
