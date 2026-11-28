package client.sin30.modules.impl.player;

import client.sin30.event.EventTarget;
import client.sin30.event.impl.*;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.*;
import net.minecraft.network.protocol.game.*;

/** Movement hold: presented as sin30°. */
public final class Stuck extends Module {
    public static Stuck INSTANCE;
    public final ModeSetting modeSetting = new ModeSetting("Mode", "sin30°").withDefault("sin30°");
    public final BooleanSetting rotations = new BooleanSetting("Rotate", false);
    public final BooleanSetting test = new BooleanSetting("Test", false);
    public final NumberSetting pulseTicks = new NumberSetting("Pulse Ticks", 0, 0, 30, 1);
    private int sin30Ticks;
    private boolean sin30Released;
    public Stuck() { super("Stuck", Category.PLAYER); INSTANCE = this; }
    @Override public void onEnable() { sin30Ticks = 0; sin30Released = false; }
    @Override public void onDisable() { sin30Ticks = 0; sin30Released = false; }
    @EventTarget public void onTick(TickEvent event) {
        int pulse = pulseTicks.getValue().intValue();
        if (pulse > 0 && ++sin30Ticks >= pulse) { sin30Released = true; sin30Ticks = 0; }
        else if (sin30Released) sin30Released = false;
        freeze();
    }
    private void freeze() { if (!sin30Released && mc.player != null) mc.player.setDeltaMovement(0, 0, 0); }
    @EventTarget public void onMotion(MotionEvent event) { freeze(); }
    @EventTarget public void onStrafe(StrafeEvent event) {
        event.setForward(0); event.setStrafe(0); event.setSprinting(false);
    }
    @EventTarget(value = 1) public void onPacket(PacketEvent event) {
        if (event.isIncoming() || mc.player == null) return;
        Object packet = event.getPacket();
        if (test.getValue() && !sin30Released && (packet instanceof ServerboundInteractPacket
                || packet instanceof ServerboundUseItemPacket || packet instanceof ServerboundPlayerActionPacket)) {
            sin30Released = true; return;
        }
        if (!sin30Released && packet instanceof ServerboundMovePlayerPacket move
                && (!rotations.getValue() || !move.hasRotation())) event.setCancelled(true);
    }
    @EventTarget public void onWorldChange(WorldChangeEvent event) { setEnabled(false); }
    @EventTarget public void onDisconnect(DisconnectEvent event) { setEnabled(false); }
}
