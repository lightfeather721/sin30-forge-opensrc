package client.sin30.modules.impl.combat.antikb;

import java.util.HashMap;
import java.util.Optional;
import client.sin30.ClientBase;
import client.sin30.event.impl.DisconnectEvent;
import client.sin30.event.impl.EntityHurtEvent;
import client.sin30.event.impl.GameTickEvent;
import client.sin30.event.impl.MotionEvent;
import client.sin30.event.impl.PreMotionEvent;
import client.sin30.event.impl.ReceivePacketEvent;
import client.sin30.event.impl.Render2DEvent;
import client.sin30.event.impl.RenderEvent;
import client.sin30.event.impl.RotationEvent;
import client.sin30.event.impl.SprintEvent;
import client.sin30.event.impl.StrafeEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.event.impl.UseItemRayTraceEvent;
import client.sin30.event.impl.EntityRemoveEvent;

public abstract class AntiKBMode
extends ClientBase {
    protected final String name;
    private static final HashMap<Class<? extends AntiKBMode>, AntiKBMode> modes = new HashMap<>();

    public AntiKBMode(String string) {
        this.name = string;
    }

    public static void initModes() {
        modes.put(AttackReduceVelocityMode.class, new AttackReduceVelocityMode());
        modes.put(VlNoKbMode.class, new VlNoKbMode());
        modes.put(NoXZMode.class, new NoXZMode());
    }

    public abstract void onEnable();

    public abstract void onDisable();

    public abstract String getName();

    public static Optional<AntiKBMode> findMode(String string) {
        return modes.values().stream().filter(antiKBMode -> antiKBMode.name.equals(string)).findFirst();
    }

    public abstract void onRotation(RotationEvent var1);

    public abstract void onReceivePacket(ReceivePacketEvent var1);

    public abstract void onDisconnect(DisconnectEvent var1);

    public abstract void onPreMotion(PreMotionEvent var1);

    public abstract void onGameTick(GameTickEvent var1);

    public abstract void onSprint(SprintEvent var1);

    public abstract void onTick(TickEvent var1);

    public abstract void onStrafe(StrafeEvent var1);

    public abstract void onMotion(MotionEvent var1);

    public void onEntityHurt(EntityHurtEvent event) {
    }

    public void onItemUseRayTrace(UseItemRayTraceEvent event) {
    }

    public void onAttack(EntityRemoveEvent event) {
    }

    public void onRender(RenderEvent renderEvent) {
    }

    public void onRender2D(Render2DEvent render2DEvent) {
    }

    public boolean isActive() {
        return false;
    }

    /** Shared vanilla jump gate used by NoXZ's optional jump reset. */
    protected static boolean canJumpNow(net.minecraft.client.player.LocalPlayer player) {
        return player != null
                && player.onGround()
                && !player.onClimbable()
                && !player.isInWater()
                && !player.isInLava()
                && !player.isPassenger()
                && !player.getAbilities().flying;
    }
}
