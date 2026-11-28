package client.sin30.event.impl;

import net.minecraft.world.entity.Entity;
import client.sin30.event.Event;


public final class AttackEntityEvent extends Event {
    public enum Source { MANUAL, KILL_AURA, ATTACK_REDUCE }
    private static final ThreadLocal<Source> CURRENT_SOURCE = ThreadLocal.withInitial(() -> Source.MANUAL);
    private final Entity entity;
    private final Source source;

    public AttackEntityEvent(Entity entity) {
        this.entity = entity;
        this.source = currentSource();
    }

    public Entity entity() {
        return this.entity;
    }
    public Source source() { return source; }
    public static Source currentSource() { return CURRENT_SOURCE.get(); }
    public static void runAs(Source source, Runnable action) {
        Source previous = CURRENT_SOURCE.get();
        CURRENT_SOURCE.set(source);
        try { action.run(); }
        finally {
            if (previous == Source.MANUAL) CURRENT_SOURCE.remove();
            else CURRENT_SOURCE.set(previous);
        }
    }
}
