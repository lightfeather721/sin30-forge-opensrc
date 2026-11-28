package client.sin30.modules;

import client.sin30.ClientBase;
import client.sin30.Sin30Client;
import client.sin30.settings.Setting;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.Getter;

public abstract class Module extends ClientBase {
    @Getter private final String name;
    @Getter private final Category category;
    @Getter private final KeyBind bind;
    @Getter private final List<Setting<?>> settings = new ArrayList<>();
    @Getter private boolean enabled;
    private static final java.util.concurrent.atomic.AtomicLong ENABLE_ORDER = new java.util.concurrent.atomic.AtomicLong();
    @Getter private long enabledOrder;
    private boolean registered;
    private int transitionDepth;
    private int keyCode;
    protected Module(String name, Category category) { this(name, category, 0); }
    protected Module(String name, Category category, int key) {
        this.name = name; this.category = category; this.keyCode = key; this.bind = new KeyBind(key);
    }
    public int getKey() { return keyCode; }
    public void setKey(int key) { keyCode = key; bind.setKey(key); }
    public void addSetting(Setting<?> s) { if (!settings.contains(s)) settings.add(s); }
    public void registerSettings() {
        for (Class<?> type = getClass(); type != Module.class; type = type.getSuperclass()) {
            for (Field f : type.getDeclaredFields()) {
                if (!Setting.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Setting<?> s = (Setting<?>) f.get(Modifier.isStatic(f.getModifiers()) ? null : this);
                    if (s != null) addSetting(s);
                } catch (ReflectiveOperationException e) { throw new IllegalStateException("Settings: " + name, e); }
            }
        }
        settings.sort(Comparator.comparingLong(Setting::getRegistrationOrder));
    }
    public void setEnabled(boolean value) {
        if (enabled == value) return;
        boolean before = enabled;
        boolean outer = transitionDepth++ == 0;
        try { applyEnabled(value); }
        finally { transitionDepth--; }
        if (outer && before != enabled && Sin30Client.instance != null
                && Sin30Client.instance.getNotificationManager() != null) {
            Sin30Client.instance.getNotificationManager().moduleToggled(name, enabled);
        }
    }
    private void applyEnabled(boolean value) {
        enabled = value;
        if (value) {
            enabledOrder = ENABLE_ORDER.incrementAndGet();
            if (!registered) { Sin30Client.getInstance().getEventBus().register(this); registered = true; }
            try { onEnable(); } catch (RuntimeException e) {
                enabled = false;
                try { onDisable(); } catch (RuntimeException cleanup) { e.addSuppressed(cleanup); }
                Sin30Client.getInstance().getEventBus().unregister(this); registered = false;
                throw e;
            }
        } else {
            try { onDisable(); } finally {
                if (!keepRegisteredWhenDisabled()) { Sin30Client.getInstance().getEventBus().unregister(this); registered = false; }
            }
        }
    }
    public void toggle() { setEnabled(!enabled); }
    protected void onEnable() { }
    protected void onDisable() { }
    protected boolean keepRegisteredWhenDisabled() { return false; }
    public boolean isHidden() { return false; }
}
