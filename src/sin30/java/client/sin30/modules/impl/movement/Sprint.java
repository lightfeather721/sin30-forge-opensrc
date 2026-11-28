package client.sin30.modules.impl.movement;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.RotationEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;

/** Keeps the sprint key held while moving forward, and restores input on disable. */
public final class Sprint extends Module {
    private Boolean previousToggleSprint;

    public Sprint() { super("Sprint", Category.MOVEMENT); }

    @Override protected void onEnable() {
        if (mc != null && mc.options != null) previousToggleSprint = mc.options.toggleSprint().get();
    }

    @EventTarget public void onRotation(RotationEvent event) {
        if (mc == null || mc.player == null) return;
        if (client.sin30.modules.impl.player.InvManager.isInventoryWalkTransitionActive()
                || GuiMove.INSTANCE != null && GuiMove.INSTANCE.isEnabled() && client.sin30.modules.impl.player.InvManager.isPerformingAction) return;
        mc.options.toggleSprint().set(false);
        KeyMapping.set(mc.options.keySprint.getKey(), true);
    }

    @Override protected void onDisable() {
        if (mc == null || mc.options == null) return;
        if (previousToggleSprint != null) {
            mc.options.toggleSprint().set(previousToggleSprint);
            previousToggleSprint = null;
        }
        KeyMapping.set(mc.options.keySprint.getKey(), InputConstants.isKeyDown(
                mc.getWindow().getWindow(), mc.options.keySprint.getKey().getValue()));
    }
}
