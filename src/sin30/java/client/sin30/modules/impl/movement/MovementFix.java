package client.sin30.modules.impl.movement;

import client.sin30.event.EventTarget;
import client.sin30.event.impl.SprintEvent;
import client.sin30.event.impl.StrafeEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.utils.game.MovementUtil;
import client.sin30.utils.rotation.RotationHandler;


public final class MovementFix extends Module {
    public static MovementFix INSTANCE;

    private final ModeSetting mode = new ModeSetting("Mode", "Normal", "Sprint Only").withDefault("Normal");

    public MovementFix() {
        super("MovementFix", Category.MOVEMENT);
        INSTANCE = this;
        

    }

    @EventTarget(value = 1)
    public void onStrafe(StrafeEvent event) {
        if (!mode.is("Normal") || !hasSilentRotation()) {
            return;
        }
        if (Scaffold.INSTANCE != null && Scaffold.INSTANCE.isEnabled() && Scaffold.INSTANCE.isAttackReduceClient()
                && !Scaffold.INSTANCE.attackReduceMovementFix.getValue()) return;
        float targetYaw = RotationHandler.targetRotation.getYaw();
        if (!Float.isFinite(targetYaw)) return;
        MovementUtil.handleStrafe(event, targetYaw);
    }

    @EventTarget(value = 1)
    public void onSprint(SprintEvent event) {
        if (!mode.is("Sprint Only") || !hasSilentRotation() || mc.player == null) {
            return;
        }
        if (mc.player.input != null && mc.player.input.forwardImpulse > 0.0f && !mc.player.isShiftKeyDown()) {
            event.setSprint(true);
            mc.player.setSprinting(true);
        }
    }

    private static boolean hasSilentRotation() {
        return RotationHandler.isRotating && RotationHandler.targetRotation != null;
    }
}
