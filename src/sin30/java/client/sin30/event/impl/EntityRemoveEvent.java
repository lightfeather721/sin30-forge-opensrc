package client.sin30.event.impl;

import lombok.Generated;
import net.minecraft.world.entity.Entity;
import client.sin30.event.EventMarker;

public record EntityRemoveEvent(boolean dead, Entity entity)
        implements EventMarker {
    @Override
    @Generated
    public boolean dead() {
        return this.dead;
    }

    @Override
    @Generated
    public Entity entity() {
        return this.entity;
    }

    @Generated
    public EntityRemoveEvent {
    }
}