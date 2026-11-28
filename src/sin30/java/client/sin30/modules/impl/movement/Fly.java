package client.sin30.modules.impl.movement;

import client.sin30.event.EventTarget;
import client.sin30.event.impl.*;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.*;
import client.sin30.utils.game.MovementUtil;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;

/** Air Walk movement, without the unrelated flight modes. */
public final class Fly extends Module {
    public static Fly INSTANCE;
    public final ModeSetting mode = new ModeSetting("Mode", "Air Walk").withDefault("Air Walk");
    public final NumberSetting speed = new NumberSetting("Speed", 1.0, 0.1, 10.0, 0.05);
    public final BooleanSetting disableOnTeleport = new BooleanSetting("Disable on ClickTp", false);
    public final BooleanSetting viewBobbing = new BooleanSetting("View Bobbing", false);
    public final BooleanSetting fakeDamage = new BooleanSetting("Fake Damage", false);
    public final BooleanSetting smoothCamera = new BooleanSetting("Smooth Camera", false);
    private boolean initialized;
    private boolean previousSmoothCamera;
    public Fly() { super("Fly", Category.MOVEMENT); INSTANCE = this; }
    @Override public void onEnable() {
        initialized = false;
        previousSmoothCamera = mc.options != null && mc.options.smoothCamera;
        if (mc.player == null || mc.level == null) setEnabled(false);
    }
    @Override public void onDisable() {
        if (mc.options != null) mc.options.smoothCamera = previousSmoothCamera;
    }
    @EventTarget public void onRotation(RotationEvent event) {
        if (mc.player != null && mc.player.onGround() && initialized && !mc.options.keyJump.isDown()) {
            mc.player.jumpFromGround(); initialized = false;
        }
    }
    @EventTarget public void onTick(TickEvent event) {
        if (mc.player == null || mc.level == null) return;
        double configuredSpeed = speed.getValue().doubleValue();
        if (smoothCamera.getValue()) mc.options.smoothCamera = true;
        if (viewBobbing.getValue()) mc.player.oBob = mc.player.bob = 0.1f;
        MovementUtil.setSpeed(configuredSpeed);
        double vertical = mc.options.keyJump.isDown() ? Math.min(configuredSpeed, 1.0)
                : mc.options.keyShift.isDown() ? -Math.min(configuredSpeed, 1.0) : 0.0;
        var motion = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(motion.x, vertical, motion.z);
        if (fakeDamage.getValue() && mc.player.tickCount == 1) mc.player.hurtTime = 10;
    }
    @EventTarget public void onReceive(ReceivePacketEvent event) {
        if (!event.isCancelled() && event.getPacket() instanceof ClientboundPlayerPositionPacket && disableOnTeleport.getValue()) setEnabled(false);
    }
    @EventTarget public void onWorldChange(WorldChangeEvent event) { setEnabled(false); }
    @EventTarget public void onDisconnect(DisconnectEvent event) { setEnabled(false); }
}
