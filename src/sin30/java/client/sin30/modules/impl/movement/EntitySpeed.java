package client.sin30.modules.impl.movement;

import client.sin30.event.EventTarget;
import client.sin30.event.impl.StrafeEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.utils.rotation.RotationHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

/** Entity-assisted horizontal boost ported from the Grim mode. */
public final class EntitySpeed extends Module {
    public static EntitySpeed INSTANCE;
    public final ModeSetting mode = new ModeSetting("Mode", "Grim").withDefault("Grim");
    public final NumberSetting radius = new NumberSetting("Radius", 0.2, 0.0, 5.0, 0.05);
    public final BooleanSetting targetStrafe = new BooleanSetting("Target Strafe", false);
    public final ModeSetting strafeMode = new ModeSetting("Strafe Mode", "Round", "Strict").withDefault("Round");
    public final BooleanSetting voidCheck = new BooleanSetting("Void Check", true);
    public final NumberSetting strafeDistance = new NumberSetting(
            "Strafe Distance", ORBIT_RADIUS, 0.5, 3.0, 0.05,
            () -> this.strafeMode.is("Round"));

    private static final double ORBIT_RADIUS = 0.75;
    private static final double CHASE_MARGIN = 0.3;
    private static final double RADIAL_GAIN = 2.5;
    private static final double MIN_DISTANCE = 0.5;
    private static final double MIN_ORBIT = 0.55;
    private static final double RADIAL_STEP_SIN = 0.7071067811865475;
    private static final double VOID_LOOKAHEAD = 0.8;
    private static final int VOID_SCAN_DEPTH = 5;
    private static final int VOID_FLIP_COOLDOWN = 10;
    private static final double SLOT_HYSTERESIS = 0.05;
    private static final double STRICT_LEAD_FACTOR = 1.5;
    private static final double STRICT_MAX_LEAD = 0.5;
    private static final double CHASE_CLOSING = 0.03;
    private static final double CHASE_ESCAPE = 0.35;

    private LivingEntity strafeTarget;
    private int strafeDirectionSign = 1;
    private int inputForward;
    private int inputStrafe;
    private int lastSlot;
    private int flipCooldown;
    private double radialAccumulator;

    public EntitySpeed() {
        super("EntitySpeed", Category.MOVEMENT);
        INSTANCE = this;
    }

    @Override
    protected void onDisable() {
        clearStrafeState();
    }

    @EventTarget
    public void onTick(TickEvent event) {
        if (!mode.is("Grim") || mc == null || mc.player == null || mc.level == null) return;

        AABB expandedBox = mc.player.getBoundingBox().inflate(radius.getValue().doubleValue());
        List<ArmorStand> armorStands = mc.level.getEntitiesOfClass(ArmorStand.class, expandedBox, entity -> true);
        List<LivingEntity> nearbyEntities = mc.level.getEntitiesOfClass(
                LivingEntity.class, expandedBox, entity -> entity != mc.player);
        updateStrafeTarget(armorStands, nearbyEntities);

        if (targetStrafe.getValue() && strafeTarget != null) computeOrbit(strafeTarget);

        if (mc.player.onGround()) return;

        boolean hasNearbyEntities = !nearbyEntities.isEmpty();
        if (armorStands.size() <= 1 && !hasNearbyEntities) return;

        Vec3 velocity = mc.player.getDeltaMovement();
        double value = 0.6;
        double speedX = velocity.x <= 0.0 ? -value * 0.1 : value * 0.1;
        double speedZ = velocity.z <= 0.0 ? -value * 0.1 : value * 0.1;
        mc.player.setDeltaMovement(velocity.x + speedX, velocity.y, velocity.z + speedZ);
    }

    @EventTarget(3)
    public void onStrafe(StrafeEvent event) {
        if (!mode.is("Grim") || !targetStrafe.getValue() || strafeTarget == null
                || mc == null || mc.player == null) return;
        event.setForward(inputForward);
        event.setStrafe(inputStrafe);
    }

    private void updateStrafeTarget(List<ArmorStand> armorStands, List<LivingEntity> nearbyEntities) {
        if (!targetStrafe.getValue()) {
            clearStrafeState();
            return;
        }
        if (strafeTarget != null) {
            double retainRange = Math.max(strafeDistance.getValue().doubleValue() + CHASE_MARGIN, 1.0);
            if (!strafeTarget.isRemoved()
                    && mc.player.distanceToSqr(strafeTarget) <= retainRange * retainRange) return;
            clearStrafeState();
        }
        if (armorStands.size() <= 1 && nearbyEntities.isEmpty()) return;
        strafeTarget = nearbyEntities.stream()
                .min(Comparator.comparingDouble(entity -> mc.player.distanceToSqr(entity)))
                .orElse(armorStands.stream()
                        .min(Comparator.comparingDouble(entity -> mc.player.distanceToSqr(entity)))
                        .orElse(null));
    }

    private void computeOrbit(LivingEntity target) {
        double dx = mc.player.getX() - target.getX();
        double dz = mc.player.getZ() - target.getZ();
        double distance = Math.hypot(dx, dz);
        if (distance < 1.0E-3) {
            inputForward = 1;
            inputStrafe = 0;
            return;
        }

        double radialX = dx / distance;
        double radialZ = dz / distance;
        Vec3 targetMotion = target.getDeltaMovement();
        if (targetMotion == null) targetMotion = Vec3.ZERO;
        Vec3 ownMotion = mc.player.getDeltaMovement();
        double closing = (ownMotion.x - targetMotion.x) * radialX + (ownMotion.z - targetMotion.z) * radialZ;
        double dirX;
        double dirZ;
        double orbitRadius = strafeDistance.getValue().doubleValue();
        double minOrbit = Math.min(MIN_ORBIT, orbitRadius);
        double chaseStart = orbitRadius + CHASE_MARGIN;
        if (strafeMode.is("Strict")) {
            double lead = Math.min(STRICT_MAX_LEAD,
                    Math.hypot(targetMotion.x, targetMotion.z) * STRICT_LEAD_FACTOR);
            double aheadX = dx - targetMotion.x * lead;
            double aheadZ = dz - targetMotion.z * lead;
            double ahead = Math.hypot(aheadX, aheadZ);
            if (ahead < 1.0E-6) {
                aheadX = dx;
                aheadZ = dz;
                ahead = 1.0;
            }
            dirX = -aheadX / ahead;
            dirZ = -aheadZ / ahead;
            radialAccumulator = 0.0;
        } else if (distance > chaseStart || closing > CHASE_CLOSING) {
            radialAccumulator = 0.0;
            double tangentX = -radialZ * strafeDirectionSign;
            double tangentZ = radialX * strafeDirectionSign;
            double kappa = Math.max(
                    0.35 + 0.65 * clamp((distance - chaseStart) / chaseStart, 0.0, 1.0),
                    clamp(closing / CHASE_ESCAPE, 0.0, 1.0));
            dirX = -radialX * kappa + tangentX * (1.0 - kappa);
            dirZ = -radialZ * kappa + tangentZ * (1.0 - kappa);
        } else {
            double tangentX = -radialZ * strafeDirectionSign;
            double tangentZ = radialX * strafeDirectionSign;
            if (voidCheck.getValue()) {
                if (flipCooldown > 0) {
                    flipCooldown--;
                } else if (isVoidAhead(tangentX, tangentZ)) {
                    strafeDirectionSign = -strafeDirectionSign;
                    flipCooldown = VOID_FLIP_COOLDOWN;
                    tangentX = -tangentX;
                    tangentZ = -tangentZ;
                }
            }
            double speed = horizontalSpeed();
            double chord = speed * speed / (2.0 * Math.max(distance, MIN_DISTANCE));
            double desired = (orbitRadius - distance) * RADIAL_GAIN - chord;
            double stepRadial = Math.max(0.02, speed * RADIAL_STEP_SIN);
            radialAccumulator = clamp(radialAccumulator + desired, -stepRadial, stepRadial);
            int radialMode = 0;
            if (radialAccumulator <= -stepRadial && distance - stepRadial > minOrbit) {
                radialAccumulator += stepRadial;
                radialMode = -1;
            } else if (radialAccumulator >= stepRadial) {
                radialAccumulator -= stepRadial;
                radialMode = 1;
            }
            dirX = tangentX + radialX * radialMode;
            dirZ = tangentZ + radialZ * radialMode;
        }

        double length = Math.hypot(dirX, dirZ);
        if (length < 1.0E-6) {
            dirX = -radialX;
            dirZ = -radialZ;
            length = 1.0;
        }
        dirX /= length;
        dirZ /= length;

        float moveYaw = movementYawDegrees();
        boolean strict = strafeMode.is("Strict");
        int bestSlot = 0;
        double bestScore = -2.0;
        for (int slot = -4; slot <= 4; slot++) {
            if (strict && (slot >= 3 || slot <= -3)) continue;
            double angle = Math.toRadians(moveYaw + slot * 45.0);
            double dot = -Math.sin(angle) * dirX + Math.cos(angle) * dirZ;
            if (slot == lastSlot) dot += SLOT_HYSTERESIS;
            if (dot > bestScore) {
                bestScore = dot;
                bestSlot = slot;
            }
        }
        lastSlot = bestSlot;
        applySlot(bestSlot);
    }

    private void applySlot(int slot) {
        switch (slot) {
            case 0 -> { inputForward = 1; inputStrafe = 0; }
            case 1 -> { inputForward = 1; inputStrafe = -1; }
            case -1 -> { inputForward = 1; inputStrafe = 1; }
            case 2 -> { inputForward = 0; inputStrafe = -1; }
            case -2 -> { inputForward = 0; inputStrafe = 1; }
            case 3 -> { inputForward = -1; inputStrafe = -1; }
            case -3 -> { inputForward = -1; inputStrafe = 1; }
            default -> { inputForward = -1; inputStrafe = 0; }
        }
    }

    private double horizontalSpeed() {
        Vec3 motion = mc.player.getDeltaMovement();
        return Math.hypot(motion.x, motion.z);
    }

    private float movementYawDegrees() {
        if (RotationHandler.isRotating && RotationHandler.targetRotation != null) {
            return RotationHandler.targetRotation.getYaw();
        }
        return mc.player.getYRot();
    }

    private boolean isVoidAhead(double tangentX, double tangentZ) {
        if (mc.level == null) return false;
        double x = mc.player.getX() + tangentX * VOID_LOOKAHEAD;
        double z = mc.player.getZ() + tangentZ * VOID_LOOKAHEAD;
        BlockPos origin = BlockPos.containing(x, mc.player.getY(), z);
        for (int i = 0; i < VOID_SCAN_DEPTH; i++) {
            BlockPos pos = origin.below(i);
            if (!mc.level.getBlockState(pos).getCollisionShape(mc.level, pos).isEmpty()) return false;
        }
        return true;
    }

    private void clearStrafeState() {
        strafeTarget = null;
        inputForward = 0;
        inputStrafe = 0;
        strafeDirectionSign = 1;
        flipCooldown = 0;
        lastSlot = 0;
        radialAccumulator = 0.0;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
