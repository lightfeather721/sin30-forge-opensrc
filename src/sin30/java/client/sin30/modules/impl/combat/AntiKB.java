package client.sin30.modules.impl.combat;

import client.sin30.event.EventTarget;
import client.sin30.event.impl.*;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.modules.impl.combat.antikb.AntiKBMode;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.utils.rotation.Rotation;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;

/** AttackReduce, including optional ALink buffering and the shared status HUD. */
public final class AntiKB extends Module {
    private static final long POSITION_SUSPENSION_NANOS = 500_000_000L;
    public static AntiKB INSTANCE;
    public static Rotation rotation;
    public static final ModeSetting mode = new ModeSetting("Mode", "AttackReduce", "VL NoKB", "NoXZ").withDefault("AttackReduce");
    public final ModeSetting attackReduceAirMode = new ModeSetting("Air Mode", "Ground", "Air").withDefault("Ground")
            .withVisibility(this::isAttackReduceClient);
    public final BooleanSetting attackReduceALink = new BooleanSetting("ALink", true, this::isAttackReduceClient);
    public final NumberSetting attackReduceAttackAmount = new NumberSetting("Attack Reduce", 2, 0, 8, 1, this::isAttackReduceClient);
    public final NumberSetting attackReduceTimeout = new NumberSetting("Timeout", 5, 5, 120, 1,
            () -> isAttackReduceClient() && attackReduceALink.getValue());
    public final BooleanSetting attackReduceMovementFix = new BooleanSetting("Movement Fix", true, this::isAttackReduceClient);
    public final BooleanSetting attackReducePrediction = new BooleanSetting("Prediction", true, this::isAttackReduceClient);
    public final BooleanSetting attackReduceDebug = new BooleanSetting("Debug", true, this::isAttackReduceClient);
    public final BooleanSetting attackReduceRotate = new BooleanSetting("Rotate", true, this::isAttackReduceClient);
    public final BooleanSetting attackReduceDisableRotateWhileMining = new BooleanSetting(
            "Auto Disable Rotate While Mining", false, this::isAttackReduceClient);
    public final BooleanSetting vlNoKbOnSwing = new BooleanSetting("On Swing", false, () -> mode.is("VL NoKB"));
    public final BooleanSetting delayEnable = new BooleanSetting("Delay", true, () -> mode.is("NoXZ"));
    public final NumberSetting maxDelayTicks = new NumberSetting("Max Delay Ticks", 10, 1, 120, 1,
            () -> mode.is("NoXZ") && delayEnable.getValue());
    public final BooleanSetting autoForwards = new BooleanSetting("Auto Forwards", false, () -> mode.is("NoXZ"));
    public final BooleanSetting requireKillAura = new BooleanSetting("Require KillAura", false, () -> false);
    public final BooleanSetting jumpReset = new BooleanSetting("Jump Reset", false, () -> mode.is("NoXZ"));
    public final NumberSetting attackAmount = new NumberSetting("Attack Amount", 5, 0, 20, 1,
            () -> mode.is("NoXZ"));
    /** Deprecated hidden flag kept so older profiles still load; NoXZ always uses the shared card. */
    public final BooleanSetting renderBar = new BooleanSetting("Render Bar", true, () -> false);
    public final BooleanSetting targetEsp = new BooleanSetting("Target ESP", false, () -> false);
    public final BooleanSetting debugLog = new BooleanSetting("Debug Log", false, () -> false);
    private boolean raytraceSuspended;
    private long raytraceResumeAtNanos;
    private AntiKBMode runningMode;

    public AntiKB() {
        super("AntiKB", Category.COMBAT);
        INSTANCE = this;
        AntiKBMode.initModes();
    }

    public boolean isAttackReduceClient() { return mode.is("AttackReduce"); }
    public boolean isAttackReduceALink() { return isAttackReduceClient() && attackReduceALink.getValue(); }
    /** Rotate remains available outside a live block-breaking state. */
    public boolean isAttackReduceRotateActive() {
        if (!isAttackReduceClient() || !attackReduceRotate.getValue()) return false;
        return !attackReduceDisableRotateWhileMining.getValue()
                || mc == null || mc.gameMode == null || !mc.gameMode.isDestroying();
    }
    public boolean isActive() {
        AntiKBMode active = currentMode();
        return isEnabled() && active != null && active.isActive();
    }
    public boolean isRaytraceSuspended() { return raytraceSuspended; }
    public void setRaytraceSuspended(boolean value) {
        if (value) {
            if (!raytraceSuspended && isEnabled()) onDisable();
            raytraceSuspended = true;
            raytraceResumeAtNanos = System.nanoTime() + POSITION_SUSPENSION_NANOS;
            return;
        }
        if (!raytraceSuspended) return;
        raytraceSuspended = false;
        raytraceResumeAtNanos = 0L;
        if (isEnabled()) onEnable();
    }
    @Override protected void onEnable() { rotation = null; currentMode(); }
    @Override protected void onDisable() {
        if (runningMode != null) runningMode.onDisable();
        runningMode = null;
        rotation = null;
        raytraceSuspended = false;
        raytraceResumeAtNanos = 0L;
    }
    @EventTarget(1) public void onReceivePacket(ReceivePacketEvent event) {
        if (mode.is("AttackReduce") && event.getPacket() instanceof ClientboundPlayerPositionPacket) {
            suspendAfterPositionCorrection();
            return;
        }
        AntiKBMode active = currentMode();
        if (active != null && !event.isCancelled()) active.onReceivePacket(event);
    }
    @EventTarget public void onTick(TickEvent event) {
        if (raytraceSuspended) {
            if (System.nanoTime() >= raytraceResumeAtNanos) setRaytraceSuspended(false);
            else return;
        }
        AntiKBMode active = currentMode();
        if (active != null) active.onTick(event);
    }
    @EventTarget public void onGameTick(GameTickEvent event) {
        AntiKBMode active = currentMode();
        if (active != null) active.onGameTick(event);
    }
    @EventTarget public void onPreMotion(PreMotionEvent event) {
        AntiKBMode active = currentMode();
        if (active != null) active.onPreMotion(event);
    }
    @EventTarget public void onMotion(MotionEvent event) {
        AntiKBMode active = currentMode();
        if (active != null) active.onMotion(event);
    }
    @EventTarget public void onRotation(RotationEvent event) {
        AntiKBMode active = currentMode();
        if (active != null) active.onRotation(event);
    }
    @EventTarget public void onItemUseRayTrace(UseItemRayTraceEvent event) {
        AntiKBMode active = currentMode();
        if (active != null) active.onItemUseRayTrace(event);
    }
    @EventTarget public void onAttack(EntityRemoveEvent event) {
        AntiKBMode active = currentMode();
        if (active != null) active.onAttack(event);
    }
    @EventTarget public void onRender(RenderEvent event) {
        AntiKBMode active = currentMode();
        if (active != null) active.onRender(event);
    }
    @EventTarget public void onSprint(SprintEvent event) {
        AntiKBMode active = currentMode();
        if (active != null) active.onSprint(event);
    }
    @EventTarget(3) public void onStrafe(StrafeEvent event) {
        AntiKBMode active = currentMode();
        if (active != null) active.onStrafe(event);
    }
    @EventTarget(1) public void onEntityHurt(EntityHurtEvent event) {
        if (mc == null || mc.player == null
                || event.entity() != mc.player) return;
        AntiKBMode active = currentMode();
        if (active != null) active.onEntityHurt(event);
    }
    @EventTarget public void onDisconnect(DisconnectEvent event) {
        AntiKBMode active = raytraceSuspended ? runningMode : currentMode();
        if (active != null) active.onDisconnect(event);
        clearPositionSuspension();
    }
    @EventTarget public void onWorldChange(WorldChangeEvent event) {
        AntiKBMode active = raytraceSuspended ? runningMode : currentMode();
        if (active != null) active.onDisconnect(new DisconnectEvent());
        clearPositionSuspension();
    }

    private AntiKBMode currentMode() {
        if (raytraceSuspended) return null;
        AntiKBMode selected = AntiKBMode.findMode(mode.getValue()).orElse(null);
        if (!isEnabled()) return selected;
        if (selected == runningMode) return selected;
        if (runningMode != null) runningMode.onDisable();
        runningMode = selected;
        if (selected != null) selected.onEnable();
        return selected;
    }

    private void suspendAfterPositionCorrection() {
        setRaytraceSuspended(true);
    }

    private void clearPositionSuspension() {
        raytraceSuspended = false;
        raytraceResumeAtNanos = 0L;
    }
}
