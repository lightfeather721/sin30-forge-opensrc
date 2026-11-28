package client.sin30.modules.impl.combat;

import com.mojang.blaze3d.vertex.PoseStack;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import client.sin30.ClientBase;
import client.sin30.Sin30Client;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.RenderEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.event.impl.WorldChangeEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.ColorSetting;
import client.sin30.settings.impl.MultiSelectSetting;
import client.sin30.modules.impl.movement.Scaffold;
import client.sin30.modules.impl.player.*;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.utils.game.EntityUtil;
import client.sin30.utils.game.TeamUtil;
import client.sin30.modules.impl.render.FreeCam;
import client.sin30.utils.game.ItemUtil;
import client.sin30.utils.game.BlinkingPlayer;
import client.sin30.utils.game.RotationUtil;
import client.sin30.utils.render.RangeCircleAnimation;
import client.sin30.utils.render.RenderUtil;
import client.sin30.utils.rotation.Rotation;
import client.sin30.utils.rotation.RotationHandler;

/** Sin30-style acquire -> rotate -> raycast -> attack aura. */
public final class KillAura extends Module {
    public static KillAura INSTANCE;
    public static Entity target;
    public static Entity aimingTarget;
    public static List<Entity> targetList = new ArrayList<>();
    private static long attackLockTick = -1L;

    public final MultiSelectSetting targets = new MultiSelectSetting("Target", "Player", "Invisible", "Animals", "Mobs").withDefaults("Player", "Mobs");
    public final BooleanSetting multiAttack = new BooleanSetting("Multi Attack", true);
    public final BooleanSetting infSwitch = new BooleanSetting("Infinity Switch", false);
    public final BooleanSetting preferBaby = new BooleanSetting("Prefer Baby", false);
    public final BooleanSetting morePart = new BooleanSetting("More Particles", false);
    public final BooleanSetting ignoreSkipTicks = new BooleanSetting("Ignore skip ticks", false);
    public final BooleanSetting fakeAutoBlock = new BooleanSetting("Fake AutoBlock", true);
    public final BooleanSetting rangeCircle = new BooleanSetting("Range Circle", false);
    public final NumberSetting aimRange = new NumberSetting("Aim Range", 4.0, 1.0, 8.0, 0.1);
    public final NumberSetting attackRange = new NumberSetting("Range", 3.0, 1.0, 6.0, 0.1);
    public final NumberSetting rotationSpeed = new NumberSetting("Max Rotation Speed", 90.0, 5.0, 180.0, 1.0);
    public final NumberSetting minRotationSpeed = new NumberSetting("Min Rotation Speed", 55.0, 1.0, 180.0, 1.0);
    public final NumberSetting prediction = new NumberSetting("Prediction", 0.0, 0.0, 2.0, 0.1);
    /** One GlowESP-style picker for the complete range-circle color, including alpha. */
    public final ColorSetting rangeCircleColor = new ColorSetting("Range Circle Color", 0xFF5FEBFF);
    public final NumberSetting rangeCircleThickness = new NumberSetting("Range Circle Thickness", 2.0, 0.5, 6.0, 0.5, () -> rangeCircle.getValue());
    public final NumberSetting aps = new NumberSetting("Attack Per Second", 10.0, 1.0, 20.0, 0.5);
    public final BooleanSetting randomizeAps = new BooleanSetting("Randomize APS", true);
    public final NumberSetting minAps = new NumberSetting("Min APS", 8.0, 1.0, 20.0, 0.5, () -> randomizeAps.getValue());
    public final NumberSetting switchSize = new NumberSetting("Switch Size", 3.0, 1.0, 10.0, 1.0, () -> !infSwitch.getValue());
    public final NumberSetting switchDelay = new NumberSetting("Switch Delay (Attack Times)", 1.0, 1.0, 10.0, 1.0);
    public final NumberSetting fov = new NumberSetting("FoV", 360.0, 10.0, 360.0, 1.0);
    public final NumberSetting hurtTime = new NumberSetting("Hurt Time", 10.0, 0.0, 10.0, 1.0);
    public final ModeSetting delayMode = new ModeSetting("Delay Mode", "1.8", "1.9").withDefault("1.8");
    public final ModeSetting priorityMode = new ModeSetting("Priority", "Distance", "FoV", "Health", "Hurt Time", "None").withDefault("Distance");
    public final ModeSetting targetEsp = new ModeSetting("Target ESP", "None", "Spiral").withDefault("None");
    /** One GlowESP-style picker for the complete target spiral color, including alpha. */
    public final ColorSetting spiralColor = new ColorSetting("Spiral Color", 0xFFFF50FF);
    public final NumberSetting spiralSpeed = new NumberSetting("Spiral Speed", 1.0, 0.25, 4.0, 0.05, () -> targetEsp.is("Spiral"));
    public final ModeSetting attackMode = new ModeSetting("Attack Mode", "Single", "Switch", "Multiple").withDefault("Single");
    public final ModeSetting autoBlock = new ModeSetting("Auto Block", "None", "Fake", "Vanilla", "NCP", "Legit", "Grim", "Intave", "Old Intave", "Imperfect Vanilla", "Vanilla ReBlock", "Watchdog 1.12", "New NCP", "Universal", "Watchdog", "Dual Sword", "Watchdog 1.8").withDefault("Fake");
    public final ModeSetting rotationMode = new ModeSetting("Rotation Mode", "Legit/Normal", "Snap", "NCP", "Grim").withDefault("Legit/Normal");
    public final BooleanSetting rayCast = new BooleanSetting("Ray cast", true);
    public final BooleanSetting subtickRaycast = new BooleanSetting("Subtick Raycast", true, () -> rayCast.getValue());
    public final BooleanSetting throughWalls = new BooleanSetting("Through Walls", false);
    public final BooleanSetting silentRotations = new BooleanSetting("Silent Rotations", true);
    public final BooleanSetting ignoreTeammates = new BooleanSetting("Ignore Teammates", false);
    public final BooleanSetting attackWhilstScaffolding = new BooleanSetting("Attack whilst Scaffolding", true);
    public final BooleanSetting noSwing = new BooleanSetting("No swing", false);
    public final BooleanSetting autoDisable = new BooleanSetting("Auto disable", false);
    public final BooleanSetting badPacketsCheck = new BooleanSetting("BadPackets check", true);

    public Rotation rotation;
    public int sprintTickCounter;
    private Entity selectedTarget;
    private double clickAccumulator;
    private int successfulAttacks;
    private int targetIndex;
    private int cooldownTicks;
    private int lastWorldTick = Integer.MIN_VALUE;
    private int lastAttackTick = Integer.MIN_VALUE;
    private final RangeCircleAnimation rangeCircleAnimation = new RangeCircleAnimation();

    public KillAura() {
        super("KillAura", Category.COMBAT);
        rangeCircleColor.setVisibility(rangeCircle::getValue);
        spiralColor.setVisibility(() -> targetEsp.is("Spiral"));
        INSTANCE = this;
    }

    @Override protected void onEnable() {
        if (targetEsp.getValue() == null || !List.of(targetEsp.getModes()).contains(targetEsp.getValue())) {
            targetEsp.setValue("None");
        }
        resetState();
    }
    @Override protected void onDisable() { resetState(); }

    @Override
    protected boolean keepRegisteredWhenDisabled() {
        return true;
    }

    @EventTarget
    public void onWorldChange(WorldChangeEvent event) {
        resetState();
        this.rangeCircleAnimation.reset(0.0f);
        if (autoDisable.getValue()) setEnabled(false);
    }

    @EventTarget
    public void onDisconnect(client.sin30.event.impl.DisconnectEvent event) {
        resetState();
        this.rangeCircleAnimation.reset(0.0f);
    }

    @EventTarget
    public void onTick(TickEvent event) {
        if (!this.isEnabled()) return;
        if (isDisplacing()) { rotation = null; return; }
        if (!Sin30Client.isReady() || shouldPause()) { clearTargets(); return; }
        if (mc.player.tickCount == lastWorldTick) return;
        lastWorldTick = mc.player.tickCount;
        updateTargets();
        selectTarget();
        target = aimingTarget = selectedTarget;
        if (selectedTarget == null) {
            rotation = null;
            clickAccumulator = Math.min(clickAccumulator, 1.0);
            return;
        }
        updateRotation(calculateAimRotation(selectedTarget));
        if (cooldownTicks > 0) cooldownTicks--;
        if (delayMode.is("1.8")) {
            double max = Math.max(1.0, aps.getValue().doubleValue());
            double min = Math.min(max, Math.max(1.0, minAps.getValue().doubleValue()));
            double cps = randomizeAps.getValue() ? Mth.lerp(Math.random(), min, max) : max;
            clickAccumulator = Math.min(2.0, clickAccumulator + cps / 20.0);
        }
        // Send attack actions at the client-tick boundary, before LocalPlayer emits the next
        // movement packet. The former PositionPacketSentEvent path placed every attack after
        // the movement packet of the same tick, which Grim classifies as a Post sequence.
        // Only attack once the rotation carried by the preceding movement packet already
        // intersects the target, so moving this earlier does not create an unsent-rotation hit.
        if (shouldPauseAttack() || !isSentRotationOnTarget(selectedTarget)) return;
        if (delayMode.is("1.9")) {
            if (cooldownTicks == 0 && mc.player.getAttackStrengthScale(0.0f) >= 0.9f) doAttackInternal(true);
        } else if (clickAccumulator >= 1.0 && doAttackInternal(true)) {
            clickAccumulator -= 1.0;
        }
    }

    public void doAttack() {
        if (doAttackInternal() && delayMode.is("1.8")) clickAccumulator = Math.max(0.0, clickAccumulator - 1.0);
    }

    /** Coalesce aura and AntiKB attacks to one transaction per client tick. */
    public static boolean attackAndLock() {
        long tick = mc.level != null ? mc.level.getGameTime()
                : (mc.player != null ? mc.player.tickCount : 0);
        if (tick == attackLockTick) return false;
        attackLockTick = tick;
        return true;
    }

    /** Keep forward input during NoXZ's delay while a landing is reachable. */
    public static boolean shouldKeepSprintInDelayWindow() {
        if (mc.player == null || mc.level == null) return false;
        if (mc.player.onGround()) return true;
        if (mc.player.getDeltaMovement().y > 0 || mc.player.fallDistance <= 0.0f) return false;
        return new client.sin30.utils.game.MotionSimulator(mc.player).findLandingBlock(1) != null;
    }

    private boolean doAttackInternal() {
        return doAttackInternal(false);
    }

    private boolean doAttackInternal(boolean requireSentRotation) {
        if (selectedTarget == null || mc.player == null || mc.gameMode == null || shouldPauseAttack()) return false;
        // Several combat helpers can request an aura hit during the same client tick.
        // Coalesce those requests into one attack transaction so sprint/jump state
        // changes cannot produce duplicate attack sequences around one movement update.
        if (mc.player.tickCount == this.lastAttackTick) return false;
        List<Entity> candidates = attackMode.is("Multiple") ? new ArrayList<>(targetList) : List.of(selectedTarget);
        int remaining = attackMode.is("Multiple") && multiAttack.getValue() ? 3 : 1;
        boolean attacked = false;
        for (Entity entity : candidates) {
            if (!isValidAttack(entity)
                    || !(requireSentRotation ? isSentRotationOnTarget(entity) : isRotationOnTarget(entity))) continue;
            attackEntity(entity);
            attacked = true;
            if (isDisplacing()) break;
            if (--remaining <= 0) break;
        }
        if (attacked) this.lastAttackTick = mc.player.tickCount;
        return attacked;
    }

    public void attackEntity(Entity entity) {
        if (entity == null || mc.player == null || mc.gameMode == null || isDisplacing()) return;
        if (!silentRotations.getValue() && rotation != null) {
            mc.player.setYRot(rotation.getYaw());
            mc.player.setXRot(rotation.getPitch());
        }
        Displace displace = Displace.INSTANCE;
        if (displace != null && displace.interceptAttack(entity, client.sin30.event.impl.AttackEntityEvent.Source.KILL_AURA)) {
            rotation = null;
            return;
        }
        client.sin30.event.impl.AttackEntityEvent.runAs(client.sin30.event.impl.AttackEntityEvent.Source.KILL_AURA,
                () -> mc.gameMode.attack(mc.player, entity));
        finishAttack(entity);
    }

    /** The original aura request was deferred; account for the single replayed hit here. */
    public void completeDisplaceAttack(Entity entity) {
        if (!isEnabled() || mc.player == null) return;
        lastAttackTick = mc.player.tickCount;
        finishAttack(entity);
    }

    private void finishAttack(Entity entity) {
        if (!noSwing.getValue()) mc.player.swing(InteractionHand.MAIN_HAND);
        if (morePart.getValue()) { mc.player.crit(entity); mc.player.magicCrit(entity); }
        successfulAttacks++;
        if (delayMode.is("1.9")) cooldownTicks = Math.max(1, (int) mc.player.getCurrentItemAttackStrengthDelay());
        if (attackMode.is("Switch") && successfulAttacks >= switchDelay.getValue().intValue()) {
            successfulAttacks = 0;
            targetIndex = targetList.isEmpty() ? 0 : (targetIndex + 1) % targetList.size();
        }
    }

    private void selectTarget() {
        if (targetList.isEmpty()) { selectedTarget = null; targetIndex = 0; return; }
        if (!attackMode.is("Switch")) targetIndex = 0;
        if (targetIndex >= targetList.size()) targetIndex = 0;
        selectedTarget = targetList.get(targetIndex);
    }

    private Rotation calculateAimRotation(Entity entity) {
        RotationUtil.BestHitInfo hit = RotationUtil.getBestHit(entity, getAimRange());
        if (hit != null && hit.rotation() != null) return hit.rotation();
        AABB box = entity.getBoundingBox().move(entity.getDeltaMovement().scale(prediction.getValue().doubleValue()));
        Vec3 eye = mc.player.getEyePosition();
        return RotationUtil.rotationTo(eye, RotationUtil.closestPoint(eye, box)).snapToSensitivity(mc.options.sensitivity().get().floatValue());
    }

    private void updateRotation(Rotation wanted) {
        if (wanted == null) { rotation = null; return; }
        Rotation current = RotationHandler.prevRotation != null ? RotationHandler.prevRotation
                : rotation != null ? rotation : new Rotation(mc.player.getYRot(), mc.player.getXRot());
        if (rotationMode.is("Snap")) { rotation = wanted; return; }
        double max = Math.max(1.0, rotationSpeed.getValue().doubleValue());
        double min = Math.min(max, Math.max(1.0, minRotationSpeed.getValue().doubleValue()));
        rotation = RotationUtil.smoothRotation(current, wanted, Mth.lerp(Math.random(), min, max));
        if (rotation == null || !Float.isFinite(rotation.getYaw()) || !Float.isFinite(rotation.getPitch())) rotation = wanted;
    }

    private boolean isRotationOnTarget(Entity entity) {
        if (!rayCast.getValue()) return distanceToBox(entity.getBoundingBox()) <= getAttackRange();
        Rotation active = RotationHandler.isRotating && RotationHandler.targetRotation != null ? RotationHandler.targetRotation : rotation;
        return isRotationOnTarget(entity, active);
    }

    private boolean isSentRotationOnTarget(Entity entity) {
        if (!rayCast.getValue()) return distanceToBox(entity.getBoundingBox()) <= getAttackRange();
        return isRotationOnTarget(entity, RotationHandler.sentRotation);
    }

    private boolean isRotationOnTarget(Entity entity, Rotation active) {
        if (active == null) return false;
        Vec3 eye = mc.player.getEyePosition();
        Vec3 end = eye.add(RotationUtil.directionFromRotation(active).scale(getAttackRange() + 0.05));
        Optional<Vec3> clip = entity.getBoundingBox().clip(eye, end);
        if (clip.isEmpty()) return false;
        if (!throughWalls.getValue()) {
            HitResult block = mc.level.clip(new ClipContext(eye, clip.get(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
            if (block.getType() != HitResult.Type.MISS && block.getLocation().distanceToSqr(eye) + 1.0E-5 < clip.get().distanceToSqr(eye)) return false;
        }
        return clip.get().distanceTo(eye) <= getAttackRange() + 0.05;
    }

    public void updateTargets() { targetList = getTargets(); }
    public Entity shouldPreAim() { return selectedTarget != null && isValidAttack(selectedTarget) ? selectedTarget : targetList.isEmpty() ? null : targetList.get(0); }
    public Entity getTarget() { return shouldPreAim(); }

    public boolean isValidTarget(Entity entity) {
        if (!Sin30Client.isReady() || entity == null || entity == mc.player
                || entity instanceof BlinkingPlayer || FreeCam.isBodyEntity(entity) || !(entity instanceof LivingEntity living)) return false;
        if (AntiBots.INSTANCE != null && AntiBots.INSTANCE.isEnabled() && (AntiBots.isBot(entity) || AntiBots.isBedWarsBot(entity))) return false;
        if (!living.isAlive() || living.isDeadOrDying() || living.getHealth() <= 0.0f || entity instanceof ArmorStand) return false;
        if (entity.isInvisible() && !targets.isSelected("Invisible") || ignoreTeammates.getValue() && TeamUtil.isSameTeam(entity)) return false;
        if (entity instanceof Player player) return targets.isSelected("Player") && !player.isSpectator() && !player.isSleeping() && player.getBbWidth() >= 0.5f;
        if (entity instanceof Animal || entity instanceof Squid || entity instanceof Villager) return targets.isSelected("Animals");
        if (entity instanceof Mob || entity instanceof Slime || entity instanceof Bat || entity instanceof AbstractGolem) return targets.isSelected("Mobs");
        return false;
    }

    public boolean isValidAttack(Entity entity) {
        if (mc.player == null || !isValidTarget(entity)) return false;
        if (entity instanceof LivingEntity living
                && living.hurtTime > hurtTime.getValue().intValue()
                && !this.isCriticalWindow()) return false;
        if (distanceToBox(entity.getBoundingBox()) > getAimRange()) return false;
        if (!RotationUtil.isEntityInFov(entity, fov.getValue().floatValue() * 0.5f)) return false;
        return throughWalls.getValue() || mc.player.hasLineOfSight(entity);
    }

    private boolean isCriticalWindow() {
        return Criticals.INSTANCE != null
                && Criticals.INSTANCE.isEnabled()
                && Criticals.INSTANCE.fallTicks == 2;
    }

    private List<Entity> getTargets() {
        List<Entity> candidates = new ArrayList<>();
        if (mc.player == null || mc.level == null) return candidates;
        for (Entity entity : mc.level.entitiesForRendering()) if (isValidAttack(entity)) candidates.add(entity);
        Comparator<Entity> comparator = switch (priorityMode.getValue()) {
            case "Health" -> Comparator.comparingDouble(e -> ((LivingEntity) e).getHealth());
            case "Hurt Time" -> Comparator.comparingInt(e -> ((LivingEntity) e).hurtTime);
            case "FoV" -> Comparator.comparingDouble(e -> RotationUtil.angleDiff(mc.player.getYRot(), RotationUtil.entityRotation(e).getYaw()));
            case "None" -> Comparator.comparingInt(Entity::getId);
            default -> Comparator.comparingDouble(e -> distanceToBox(e.getBoundingBox()));
        };
        candidates.sort(comparator);
        if (preferBaby.getValue() && candidates.stream().anyMatch(e -> ((LivingEntity) e).isBaby())) candidates.removeIf(e -> !((LivingEntity) e).isBaby());
        if (infSwitch.getValue() || attackMode.is("Multiple")) return candidates;
        int limit = attackMode.is("Single") ? 1 : switchSize.getValue().intValue();
        return new ArrayList<>(candidates.subList(0, Math.min(limit, candidates.size())));
    }

    private double distanceToBox(AABB box) { return RotationUtil.closestPoint(mc.player.getEyePosition(), box).distanceTo(mc.player.getEyePosition()); }
    private double getAttackRange() { return Math.min(attackRange.getValue().doubleValue(), getAimRange()); }
    private double getAimRange() { return Math.max(1.0, aimRange.getValue().doubleValue()); }

    private boolean shouldPause() {
        return isDisplacing() || mc.player == null || mc.level == null || mc.screen instanceof AbstractContainerScreen
                || ItemUtil.hasServerItem() || FreeCam.shouldSuppressPlayerInput()
                || Stuck.INSTANCE != null && Stuck.INSTANCE.isEnabled()
                || Helper.INSTANCE != null && Helper.INSTANCE.isEnabled() && Helper.targetRotation != null
                || MidPearl.INSTANCE != null && MidPearl.INSTANCE.isEnabled() && MidPearl.targetRotation != null
                || AutoWeb.INSTANCE != null && AutoWeb.INSTANCE.isEnabled() && AutoWeb.targetRotation != null;
    }

    private boolean isDisplacing() {
        return Displace.INSTANCE != null && Displace.INSTANCE.isEnabled() && Displace.INSTANCE.isFlicking();
    }

    public boolean shouldTakeScaffoldRotation() {
        if (!isEnabled() || !attackWhilstScaffolding.getValue() || selectedTarget == null
                || rotation == null || shouldPauseAttack() || !isValidAttack(selectedTarget)) {
            return false;
        }
        if (distanceToBox(selectedTarget.getBoundingBox()) > getAttackRange() + 0.05) return false;
        return delayMode.is("1.9")
                ? cooldownTicks == 0 && mc.player.getAttackStrengthScale(0.0f) >= 0.9f
                : clickAccumulator >= 1.0;
    }

    private boolean shouldPauseAttack() {
        return shouldPause() || !attackWhilstScaffolding.getValue() && Scaffold.INSTANCE != null && Scaffold.INSTANCE.isEnabled() || !mc.player.getUseItem().isEmpty() || mc.screen != null
                || badPacketsCheck.getValue() && !ignoreSkipTicks.getValue() && !ClientBase.delayPackets.isEmpty();
    }

    private void resetState() {
        targetIndex = successfulAttacks = cooldownTicks = sprintTickCounter = 0;
        clickAccumulator = 0.0;
        lastWorldTick = lastAttackTick = Integer.MIN_VALUE;
        clearTargets();
    }
    private void clearTargets() { target = aimingTarget = selectedTarget = null; rotation = null; targetList.clear(); }

    @EventTarget
    public void onRender(RenderEvent event) {
        float circleVisibility = this.rangeCircleAnimation.update(this.isEnabled() && rangeCircle.getValue());
        boolean drawCircle = circleVisibility > 0.0f;
        boolean drawTargetEsp = this.isEnabled() && !targetEsp.is("None");
        if ((!drawCircle && !drawTargetEsp) || mc.gameRenderer == null || mc.player == null) return;
        PoseStack pose = event.poseStack();
        pose.pushPose();
        try {
            Camera camera = mc.gameRenderer.getMainCamera();
            Vec3 cameraPos = camera.getPosition();
            pose.translate(-cameraPos.x(), -cameraPos.y(), -cameraPos.z());
            int circle = rangeCircleColor.getValue();
            float circleAlpha = ((circle >>> 24) & 0xFF) / 255.0f;
            if (drawCircle) RenderUtil.drawAimRangeCircle(pose, mc.player, event.partialTick(),
                    (float)getAimRange() * this.rangeCircleAnimation.radiusScale(),
                    (circle >>> 16) & 0xFF, (circle >>> 8) & 0xFF, circle & 0xFF,
                    rangeCircleThickness.getValue().floatValue(),
                    this.rangeCircleAnimation.opacity() * circleAlpha);
            Entity entity = aimingTarget;
            if (entity == null || !drawTargetEsp) return;
            this.drawTargetEsp(pose, entity, event.partialTick());
        } finally { pose.popPose(); }
    }

    public boolean hasTargetEsp() {
        return !this.targetEsp.is("None");
    }

    public void drawTargetEsp(PoseStack pose, Entity entity, float partialTick) {
        if (pose == null || entity == null || !this.hasTargetEsp()) return;
        switch (this.targetEsp.getValue()) {
            case "Spiral" -> RenderUtil.drawSpiralEffect(pose, entity, partialTick,
                    this.spiralColor.getValue(), this.spiralSpeed.getValue().floatValue());
            default -> { }
        }
    }



}
