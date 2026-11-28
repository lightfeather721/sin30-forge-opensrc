package client.sin30.modules.impl.player.helper;

import lombok.Getter;
import client.sin30.ClientBase;
import client.sin30.event.impl.MotionEvent;
import client.sin30.event.impl.PreMotionEvent;
import client.sin30.event.impl.RenderEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.utils.rotation.Rotation;
import net.minecraft.world.phys.AABB;

public abstract class HelperBase
extends ClientBase {
    @Getter
    private final String name;

    public HelperBase(String string) {
        this.name = string;
    }

    public void onEnable() {
    }

    public void onDisable() {
    }

    public void onTick(TickEvent tickEvent) {
    }

    public void onMotion(MotionEvent motionEvent) {
    }

    public void onRender(RenderEvent renderEvent) {
    }

    /** World-space marker consumed by Helper's shared glow pass. */
    public AABB getRenderBox() {
        return null;
    }

    /** Packed ARGB color for the world-space marker. */
    public int getRenderColor() {
        return 0;
    }

    public void onPreMotion(PreMotionEvent preMotionEvent) {
    }

    public boolean isActive() {
        return false;
    }

    public Rotation getTargetRotation() {
        return null;
    }

    }
