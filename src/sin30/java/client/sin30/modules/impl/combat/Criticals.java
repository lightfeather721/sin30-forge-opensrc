package client.sin30.modules.impl.combat;

import client.sin30.event.EventTarget;
import client.sin30.event.impl.SprintEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;

/**
 * Criticals: releases sprint only inside the short falling window before a critical hit.
 *
 * The module exposes no settings. It tracks the short falling
 * window before a critical hit and releases sprint only while moving forward
 * toward the current KillAura target.
 */
public final class Criticals extends Module {
    public static Criticals INSTANCE;

    public int fallTicks;
    private boolean stopSprinting;

    public Criticals() {
        super("Criticals", Category.COMBAT);
        INSTANCE = this;
    }

    @Override
    protected void onEnable() {
        this.fallTicks = 0;
        this.stopSprinting = false;
    }

    @Override
    protected void onDisable() {
        this.fallTicks = 0;
        this.stopSprinting = false;
    }

    @EventTarget(value = 0)
    public void onTick(TickEvent event) {
        if (!this.isEnabled() || !this.canCrit() || mc.player.fallDistance >= 1.0f) {
            this.fallTicks = 0;
        } else {
            this.fallTicks++;
        }
    }

    @EventTarget(value = 4)
    public void prepareSprintStop(TickEvent event) {
        this.stopSprinting = this.isEnabled()
                && this.fallTicks > 0
                && this.fallTicks < 3
                && mc.player != null
                && mc.player.isSprinting()
                && KillAura.INSTANCE != null
                && KillAura.INSTANCE.isEnabled()
                && KillAura.target != null;
    }

    /** SprintEvent is emitted at the client keyboard-input boundary, not once per tick. */
    @EventTarget(value = 4)
    public void onSprint(SprintEvent event) {
        if (!this.stopSprinting) return;
        this.stopSprinting = false;

        if (mc.player == null || mc.player.input == null
                || this.fallTicks <= 0 || this.fallTicks >= 3
                || !this.canCrit() || !mc.player.isSprinting()
                || KillAura.INSTANCE == null || !KillAura.INSTANCE.isEnabled()
                || KillAura.target == null
                || mc.player.input.forwardImpulse <= 0.0f
                || event.getSource() != SprintEvent.Source.INPUT) {
            return;
        }

        event.setSprint(false);
        mc.player.setSprinting(false);
        mc.options.keySprint.setDown(false);
    }

    private boolean canCrit() {
        return mc != null && mc.player != null
                && mc.player.fallDistance > 0.0f
                && !mc.player.onGround()
                && !mc.player.onClimbable()
                && !mc.player.isInWater()
                && !mc.player.isSleeping()
                && !mc.player.isPassenger();
    }
}
