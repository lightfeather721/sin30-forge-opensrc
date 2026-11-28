package client.sin30.modules.impl.combat.antikb;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import client.sin30.event.impl.DisconnectEvent;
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
import client.sin30.modules.impl.combat.AntiKB;

/**
 * Matrix AntiKB implementation, exposed as the sin30 "VL NoKB" mode.
 *
 * Matrix's client branch cancels the player's velocity packet and writes a zero
 * movement vector. The optional On Swing gate is carried over from the original
 * shared sin30-mode setting.
 */
public final class VlNoKbMode extends AntiKBMode {
    public static VlNoKbMode INSTANCE;
    private boolean suppressedThisTick;

    public VlNoKbMode() {
        super("VL NoKB");
        INSTANCE = this;
    }

    @Override public String getName() { return "VL NoKB"; }

    @Override public boolean isActive() { return suppressedThisTick; }

    @Override public void onEnable() { suppressedThisTick = false; }

    @Override public void onDisable() {
        suppressedThisTick = false;
        AntiKB.rotation = null;
    }

    @Override
    public void onReceivePacket(ReceivePacketEvent event) {
        if (mc.player == null
                || !(event.getPacket() instanceof ClientboundSetEntityMotionPacket packet)
                || packet.getId() != mc.player.getId()) return;
        AntiKB antiKB = AntiKB.INSTANCE;
        if (antiKB != null && antiKB.vlNoKbOnSwing.getValue() && !mc.player.swinging) return;

        event.setCancelled(true);
        mc.player.setDeltaMovement(0.0, 0.0, 0.0);
        suppressedThisTick = true;
    }

    @Override public void onTick(TickEvent event) { suppressedThisTick = false; }
    @Override public void onDisconnect(DisconnectEvent event) { suppressedThisTick = false; }
    @Override public void onRotation(RotationEvent event) { }
    @Override public void onPreMotion(PreMotionEvent event) { }
    @Override public void onGameTick(GameTickEvent event) { }
    @Override public void onSprint(SprintEvent event) { }
    @Override public void onStrafe(StrafeEvent event) { }
    @Override public void onMotion(MotionEvent event) { }
    @Override public void onRender(RenderEvent event) { }
    @Override public void onRender2D(Render2DEvent event) { }
}
