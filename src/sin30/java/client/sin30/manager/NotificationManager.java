package client.sin30.manager;

import client.sin30.ClientBase;
import client.sin30.utils.misc.ModuleToggleSound;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.LongSupplier;

public final class NotificationManager extends ClientBase {
    public static final int MAX_VISIBLE = 3;
    private static final long LIFETIME = 3500, ENTER = 180, EXIT = 240;
    public enum State { ENABLED, DISABLED, INFO }
    public record Card(String title, String message, int color, State state, float visibility, float remaining) { }
    private record Notice(String title, String message, int color, State state, long created) { }
    private final ArrayDeque<Notice> notices = new ArrayDeque<>();
    private final LongSupplier clock;
    private final ModuleToggleSound toggleSound;
    private boolean moduleNoticesEnabled;

    public NotificationManager() { this(System::currentTimeMillis); }
    NotificationManager(LongSupplier clock) { this(clock, new ModuleToggleSound()); }
    NotificationManager(LongSupplier clock, ModuleToggleSound toggleSound) {
        this.clock = clock; this.toggleSound = toggleSound;
    }

    /** Called after defaults and the startup configuration have finished restoring. */
    public synchronized void enableModuleNotices() { moduleNoticesEnabled = true; }

    public synchronized void moduleToggled(String name, boolean enabled) {
        if (!moduleNoticesEnabled) return;
        toggleSound.play(enabled);
        // Repeated toggles of one module update its card rather than filling the stack.
        notices.removeIf(n -> n.state != State.INFO && n.title.equals(name));
        add(name, enabled ? "Module enabled" : "Module disabled", enabled ? 0xFFFF615A : 0xFF959595,
                enabled ? State.ENABLED : State.DISABLED);
    }
    public synchronized void pushStatus(String title, String message, int color) {
        add(title, message, color, State.INFO);
    }
    private void add(String title, String message, int color, State state) {
        notices.addLast(new Notice(title, message, color | 0xFF000000, state, clock.getAsLong()));
        while (notices.size() > MAX_VISIBLE) notices.pollFirst();
    }
    public synchronized List<Card> cards() {
        long now = clock.getAsLong();
        notices.removeIf(n -> now - n.created >= LIFETIME);
        return notices.stream().map(n -> {
            long age = Math.max(0, now - n.created);
            float visibility = ease(Math.min(age / (float) ENTER, (LIFETIME - age) / (float) EXIT));
            return new Card(n.title, n.message, n.color, n.state, visibility, 1 - age / (float) LIFETIME);
        }).toList();
    }
    private static float ease(float value) { float t = Math.max(0, Math.min(1, value)); return t * t * (3 - 2 * t); }
}
