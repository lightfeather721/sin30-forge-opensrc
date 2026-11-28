package client.sin30.modules.impl.render;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.AbstractGlassBlock;
import net.minecraft.world.level.block.BarrierBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.lwjgl.glfw.GLFW;
import client.sin30.asm.Invocation;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.PacketEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.event.impl.WorldChangeEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.utils.game.BlinkingPlayer;
import client.sin30.utils.game.RotationUtil;
import client.sin30.utils.misc.ReflectionUtil;
import client.sin30.utils.rotation.Rotation;






public final class FreeCam extends Module {
    public static FreeCam INSTANCE;
    private static final int BODY_ENTITY_ID = -7319;
    private static final double CAMERA_HALF_SIZE = 0.30;

    public final ModeSetting flightMode = new ModeSetting("Flight Mode", "Default", "Creative")
            .withDefault("Default");
    public final NumberSetting horizontalSpeed = new NumberSetting("Horizontal Speed", 1.0, 0.1, 10.0, 0.1);
    public final NumberSetting verticalSpeed = new NumberSetting("Vertical Speed", 1.0, 0.1, 10.0, 0.1);

    public final BooleanSetting ignoreTransparentBlocks = new BooleanSetting("Ignore Transparent Blocks", true);
    public final BooleanSetting ignoreOpenableBlocks = new BooleanSetting("Ignore Openable Blocks", true);
    public final BooleanSetting ignoreAllCollision = new BooleanSetting("Ignore All Collision", true);
    public final BooleanSetting alwaysCheckInitialCollision = new BooleanSetting("Always Check Initial Collision", false);

    public final ModeSetting initialPerspective = new ModeSetting(
            "Initial Perspective", "Inside", "First Person", "Third Person", "Third Person Mirror")
            .withDefault("Inside");
    public final BooleanSetting renderBody = new BooleanSetting("Render Body", true);
    public final BooleanSetting showHand = new BooleanSetting("Show Hand", false);
    public final BooleanSetting fullBrightness = new BooleanSetting("Full Brightness", false);
    public final BooleanSetting showSubmersionFog = new BooleanSetting("Show Submersion Fog", false);

    public final BooleanSetting cancelOnDamage = new BooleanSetting("Cancel On Damage", true);
    public final BooleanSetting freezePlayer = new BooleanSetting("Freeze Player", false);
    public final BooleanSetting playerControl = new BooleanSetting("Player Control", false);
    public final BooleanSetting allowInteract = new BooleanSetting("Allow Interaction", false);
    public final ModeSetting interactionMode = new ModeSetting("Interaction Mode", "Camera", "Player")
            .withDefault("Camera");

    
    public final BooleanSetting cancelOnTeleport = new BooleanSetting("Cancel On ClickTp", false);
    public final BooleanSetting cancelOnMove = new BooleanSetting("Cancel On Move", false);
    public final BooleanSetting cancelOnLiquid = new BooleanSetting("Cancel On Liquid", false);
    public final BooleanSetting navigation = new BooleanSetting("Navigation", false);
    public final BooleanSetting midClickCameraTeleport = new BooleanSetting("Mid Click Camera ClickTp", false);
    public final BooleanSetting keepSneaking = new BooleanSetting("Keep Sneaking", false);

    private Vec3 position = Vec3.ZERO;
    private Vec3 lastPosition = Vec3.ZERO;
    private Vec3 cameraVelocity = Vec3.ZERO;
    private Vec3 bodyAnchor = Vec3.ZERO;
    private Vec3 lastBodyPosition = Vec3.ZERO;
    private Rotation rotation = new Rotation();
    private Rotation lastRotation = new Rotation();
    private Rotation interactionRotation = new Rotation();
    private float lastHealth;
    private CameraType previousCameraType;
    private boolean positionAvailable;
    private HitResult detachedHitResult;
    private Entity detachedCrosshairEntity;
    private BlinkingPlayer body;

    public FreeCam() {
        super("Freecam", Category.RENDER);
        INSTANCE = this;
    }

    @Override
    protected void onEnable() {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            setEnabled(false);
            return;
        }

        position = player.getEyePosition(1.0f);
        lastPosition = position;
        cameraVelocity = Vec3.ZERO;
        rotation = new Rotation(player.getYRot(), player.getXRot());
        lastRotation = rotation.clone();
        interactionRotation = rotation.clone();
        bodyAnchor = player.position();
        lastBodyPosition = bodyAnchor;
        lastHealth = player.getHealth();
        previousCameraType = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        positionAvailable = true;

        applyInitialPerspective();
        lastPosition = position;
        lastRotation = rotation.clone();
        if (renderBody.getValue()) spawnBody();
    }

    @Override
    protected void onDisable() {
        removeBody();
        finishCameraInteraction();
        positionAvailable = false;
        position = Vec3.ZERO;
        lastPosition = Vec3.ZERO;
        cameraVelocity = Vec3.ZERO;
        bodyAnchor = Vec3.ZERO;
        rotation = new Rotation();
        lastRotation = new Rotation();
        interactionRotation = new Rotation();
        if (previousCameraType != null) {
            mc.options.setCameraType(previousCameraType);
            previousCameraType = null;
        }
    }

    @EventTarget
    public void onTick(TickEvent event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            positionAvailable = false;
            setEnabled(false);
            return;
        }

        if (cancelOnDamage.getValue() && !player.isCreative() && player.getHealth() < lastHealth) {
            setEnabled(false);
            return;
        }
        if (cancelOnLiquid.getValue() && player.isInWaterOrBubble()) {
            setEnabled(false);
            return;
        }

        Vec3 bodyPosition = player.position();
        if (cancelOnMove.getValue() && !playerControl.getValue()
                && horizontalDistanceSqr(bodyPosition, lastBodyPosition) > 1.0E-10) {
            setEnabled(false);
            return;
        }

        if (freezePlayer.getValue() && !playerControl.getValue()) {
            player.setDeltaMovement(Vec3.ZERO);
            player.absMoveTo(bodyAnchor.x, bodyAnchor.y, bodyAnchor.z, player.getYRot(), player.getXRot());
            bodyPosition = bodyAnchor;
        } else {
            bodyAnchor = bodyPosition;
        }

        interactionRotation = new Rotation(player.getYRot(), player.getXRot());
        lastHealth = player.getHealth();
        lastBodyPosition = bodyPosition;

        if (renderBody.getValue()) {
            if (body == null) spawnBody();
            syncBody(player);
        } else if (body != null) {
            removeBody();
        }

        if (mc.options.getCameraType() != CameraType.FIRST_PERSON) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }

        lastPosition = position;
        lastRotation = rotation.clone();
        if (playerControl.getValue()) {
            cameraVelocity = Vec3.ZERO;
            return;
        }

        if (navigation.getValue()
                && InputConstants.isKeyDown(mc.getWindow().getWindow(), GLFW.GLFW_KEY_LEFT_CONTROL)) {
            HitResult navigationHit = trace(position, rotation, 200.0, false);
            if (navigationHit != null && navigationHit.getType() != HitResult.Type.MISS) {
                Vec3 delta = navigationHit.getLocation().subtract(position);
                if (delta.lengthSqr() > 0.0025) {
                    moveCamera(delta.normalize().scale(Math.min(horizontalSpeed.getValue().doubleValue(), delta.length())));
                }
                return;
            }
        }

        Vec3 wantedVelocity = inputVelocity();
        if (flightMode.is("Creative")) {
            double response = wantedVelocity.lengthSqr() > 1.0E-8 ? 0.45 : 0.25;
            cameraVelocity = cameraVelocity.lerp(wantedVelocity, response);
            if (wantedVelocity.lengthSqr() <= 1.0E-8 && cameraVelocity.lengthSqr() < 1.0E-6) {
                cameraVelocity = Vec3.ZERO;
            }
        } else {
            cameraVelocity = wantedVelocity;
        }
        moveCamera(cameraVelocity);
    }

    @EventTarget(4)
    public void onPacket(PacketEvent event) {
        if (event.isIncoming() && event.getPacket() instanceof ClientboundPlayerPositionPacket
                && cancelOnTeleport.getValue()) {
            setEnabled(false);
        }
    }

    @EventTarget
    public void onWorldChange(WorldChangeEvent event) {
        positionAvailable = false;
        setEnabled(false);
    }

    private void applyInitialPerspective() {
        if (initialPerspective.is("Inside")) return;
        if (initialPerspective.is("First Person")) {
            moveForwardUntilCollision(0.4);
            return;
        }
        if (initialPerspective.is("Third Person Mirror")) {
            rotation = new Rotation(rotation.getYaw() + 180.0f, -rotation.getPitch());
        }
        moveForwardUntilCollision(-4.0);
    }

    private void moveForwardUntilCollision(double distance) {
        boolean checkCollision = alwaysCheckInitialCollision.getValue() || !ignoreAllCollision.getValue();
        Vec3 direction = RotationUtil.directionFromRotation(rotation).scale(Math.signum(distance));
        double remaining = Math.abs(distance);
        while (remaining > 1.0E-6) {
            double step = Math.min(0.1, remaining);
            Vec3 movement = direction.scale(step);
            if (checkCollision && collidesAt(position.add(movement))) break;
            position = position.add(movement);
            remaining -= step;
        }
    }

    private Vec3 inputVelocity() {
        float forward = (mc.options.keyUp.isDown() ? 1.0f : 0.0f)
                - (mc.options.keyDown.isDown() ? 1.0f : 0.0f);
        float strafe = (mc.options.keyLeft.isDown() ? 1.0f : 0.0f)
                - (mc.options.keyRight.isDown() ? 1.0f : 0.0f);
        double inputLength = Math.hypot(forward, strafe);
        if (inputLength > 1.0) {
            forward /= (float) inputLength;
            strafe /= (float) inputLength;
        }

        double sprintMultiplier = mc.options.keySprint.isDown()
                ? (flightMode.is("Creative") ? 2.0 : 1.5) : 1.0;
        double hSpeed = horizontalSpeed.getValue().doubleValue() * sprintMultiplier;
        double vSpeed = verticalSpeed.getValue().doubleValue();
        double yawRadians = Math.toRadians(rotation.getYaw());
        double x = (-Math.sin(yawRadians) * forward + Math.cos(yawRadians) * strafe) * hSpeed;
        double z = (Math.cos(yawRadians) * forward + Math.sin(yawRadians) * strafe) * hSpeed;
        double y = (mc.options.keyJump.isDown() ? vSpeed : 0.0)
                - (mc.options.keyShift.isDown() ? vSpeed : 0.0);
        return new Vec3(x, y, z);
    }

    private void moveCamera(Vec3 movement) {
        if (movement.lengthSqr() <= 1.0E-12) return;
        if (ignoreAllCollision.getValue()) {
            position = position.add(movement);
            return;
        }

        Vec3 next = position;
        Vec3 xMove = new Vec3(movement.x, 0.0, 0.0);
        if (!collidesAt(next.add(xMove))) next = next.add(xMove);
        Vec3 yMove = new Vec3(0.0, movement.y, 0.0);
        if (!collidesAt(next.add(yMove))) next = next.add(yMove);
        Vec3 zMove = new Vec3(0.0, 0.0, movement.z);
        if (!collidesAt(next.add(zMove))) next = next.add(zMove);
        position = next;
    }

    private boolean collidesAt(Vec3 eyePosition) {
        if (mc.level == null) return false;
        AABB cameraBox = new AABB(
                eyePosition.x - CAMERA_HALF_SIZE,
                eyePosition.y - CAMERA_HALF_SIZE,
                eyePosition.z - CAMERA_HALF_SIZE,
                eyePosition.x + CAMERA_HALF_SIZE,
                eyePosition.y + CAMERA_HALF_SIZE,
                eyePosition.z + CAMERA_HALF_SIZE);
        BlockPos min = BlockPos.containing(cameraBox.minX, cameraBox.minY, cameraBox.minZ);
        BlockPos max = BlockPos.containing(cameraBox.maxX, cameraBox.maxY, cameraBox.maxZ);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            BlockState state = mc.level.getBlockState(pos);
            if (state.isAir() || shouldIgnoreCollision(state.getBlock())) continue;
            VoxelShape shape = state.getCollisionShape(mc.level, pos);
            if (shape.isEmpty()) continue;
            for (AABB box : shape.toAabbs()) {
                if (box.move(pos).intersects(cameraBox)) return true;
            }
        }
        return false;
    }

    private boolean shouldIgnoreCollision(Block block) {
        if (ignoreTransparentBlocks.getValue()
                && (block instanceof AbstractGlassBlock || block instanceof IronBarsBlock || block instanceof BarrierBlock)) {
            return true;
        }
        return ignoreOpenableBlocks.getValue()
                && (block instanceof FenceGateBlock || block instanceof DoorBlock || block instanceof TrapDoorBlock);
    }

    
    public static boolean captureMouseTurn(Invocation<Entity, Void> original) {
        FreeCam instance = INSTANCE;
        if (!isRunning() || instance.playerControl.getValue() || original == null) return false;
        try {
            if (original.args().size() < 2) return false;
            double xDelta = ((Number) original.args().get(0)).doubleValue();
            double yDelta = ((Number) original.args().get(1)).doubleValue();
            instance.lastRotation = instance.rotation.clone();
            instance.rotation = new Rotation(
                    instance.rotation.getYaw() + (float) (xDelta * 0.15),
                    Mth.clamp(instance.rotation.getPitch() + (float) (yDelta * 0.15), -90.0f, 90.0f));
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    
    public static void applyCameraTransform(Camera camera, Entity entity, float partialTick) {
        FreeCam instance = INSTANCE;
        if (!isRunning() || !instance.positionAvailable || entity != mc.player) return;
        float delta = Mth.clamp(partialTick, 0.0f, 1.0f);
        Vec3 cameraPosition = instance.lastPosition.lerp(instance.position, delta);
        float yaw = lerpDegrees(delta, instance.lastRotation.getYaw(), instance.rotation.getYaw());
        float pitch = Mth.lerp(delta, instance.lastRotation.getPitch(), instance.rotation.getPitch());
        ReflectionUtil.setCameraTransform(camera, cameraPosition, yaw, pitch);
    }

    
    public static void updateCrosshairTarget(float partialTick) {
        FreeCam instance = INSTANCE;
        if (!isRunning() || mc.player == null || mc.level == null || mc.gameMode == null) return;

        HitResult result;
        if (instance.playerControl.getValue() || instance.interactionMode.is("Player")) {
            Rotation playerRotation = new Rotation(mc.player.getYRot(), mc.player.getXRot());
            result = instance.traceBodyInteraction(mc.player.getEyePosition(partialTick), playerRotation);
        } else {
            float delta = Mth.clamp(partialTick, 0.0f, 1.0f);
            Vec3 start = instance.lastPosition.lerp(instance.position, delta);
            Rotation view = new Rotation(
                    lerpDegrees(delta, instance.lastRotation.getYaw(), instance.rotation.getYaw()),
                    Mth.lerp(delta, instance.lastRotation.getPitch(), instance.rotation.getPitch()));
            result = instance.trace(start, view, mc.gameMode.getPickRange(), true);
        }
        if (result == null) return;
        mc.hitResult = result;
        mc.crosshairPickEntity = result instanceof EntityHitResult entityHit ? entityHit.getEntity() : null;
    }

    public void onPhysicalMouse(int button, int action) {
        if (!isEnabled() || !positionAvailable || !midClickCameraTeleport.getValue()
                || button != GLFW.GLFW_MOUSE_BUTTON_MIDDLE || action != GLFW.GLFW_PRESS) return;
        HitResult hit = trace(position, rotation, 200.0, false);
        if (hit != null && hit.getType() != HitResult.Type.MISS) {
            lastPosition = position;
            position = position.lerp(hit.getLocation(), 0.9);
        }
    }

    
    public static void prepareCameraInteraction() {
        FreeCam instance = INSTANCE;
        if (!isRunning() || !instance.allowInteract.getValue()
                || mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (instance.detachedHitResult != null) return;

        instance.detachedHitResult = mc.hitResult;
        instance.detachedCrosshairEntity = mc.crosshairPickEntity;
        HitResult interactionHit;
        if (instance.playerControl.getValue() || instance.interactionMode.is("Player")) {
            Rotation playerRotation = new Rotation(mc.player.getYRot(), mc.player.getXRot());
            interactionHit = instance.traceBodyInteraction(mc.player.getEyePosition(1.0f), playerRotation);
        } else {
            interactionHit = instance.trace(instance.position, instance.rotation, mc.gameMode.getPickRange(), true);
        }
        if (interactionHit != null) {
            mc.hitResult = interactionHit;
            mc.crosshairPickEntity = interactionHit instanceof EntityHitResult entityHit
                    ? entityHit.getEntity() : null;
        }
    }

    
    public static void finishCameraInteraction() {
        FreeCam instance = INSTANCE;
        if (instance == null || instance.detachedHitResult == null) return;
        mc.hitResult = instance.detachedHitResult;
        mc.crosshairPickEntity = instance.detachedCrosshairEntity;
        instance.detachedHitResult = null;
        instance.detachedCrosshairEntity = null;
    }

    private HitResult trace(Vec3 start, Rotation view, double range, boolean includeEntities) {
        if (mc.player == null || mc.level == null) return null;
        Vec3 direction = RotationUtil.directionFromRotation(view);
        Vec3 end = start.add(direction.scale(range));
        BlockHitResult blockHit = mc.level.clip(new ClipContext(
                start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        HitResult best = blockHit;
        double maxDistanceSq = blockHit.getType() == HitResult.Type.MISS
                ? range * range : start.distanceToSqr(blockHit.getLocation());

        if (includeEntities) {
            AABB searchBox = new AABB(start, end).inflate(1.0);
            EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                    mc.player, start, end, searchBox,
                    entity -> entity != mc.player && entity != body
                            && !entity.isSpectator() && entity.isPickable(),
                    maxDistanceSq);
            if (entityHit != null) best = entityHit;
        }
        return best;
    }

    private HitResult traceBodyInteraction(Vec3 start, Rotation view) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return null;
        Vec3 direction = RotationUtil.directionFromRotation(view);
        double blockRange = mc.gameMode.getPickRange();
        Vec3 blockEnd = start.add(direction.scale(blockRange));
        BlockHitResult blockHit = mc.level.clip(new ClipContext(
                start, blockEnd, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));

        double entityRange = mc.gameMode.hasFarPickRange() ? 6.0 : 3.0;
        Vec3 entityEnd = start.add(direction.scale(entityRange));
        double entityDistanceSq = entityRange * entityRange;
        if (blockHit.getType() != HitResult.Type.MISS) {
            entityDistanceSq = Math.min(entityDistanceSq, start.distanceToSqr(blockHit.getLocation()));
        }
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                mc.player, start, entityEnd, new AABB(start, entityEnd).inflate(1.0),
                entity -> entity != mc.player && entity != body
                        && !entity.isSpectator() && entity.isPickable(),
                entityDistanceSq);
        return entityHit != null ? entityHit : blockHit;
    }

    private static float lerpDegrees(float delta, float start, float end) {
        return start + Mth.wrapDegrees(end - start) * delta;
    }

    private static double horizontalDistanceSqr(Vec3 first, Vec3 second) {
        double x = first.x - second.x;
        double z = first.z - second.z;
        return x * x + z * z;
    }

    private void spawnBody() {
        removeBody();
        if (mc.player == null || mc.level == null) return;
        body = new BlinkingPlayer(mc.player);
        syncBody(mc.player);
        mc.level.addPlayer(BODY_ENTITY_ID, body);
    }

    private void syncBody(LocalPlayer player) {
        if (body == null || player == null) return;
        body.absMoveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        body.yRotO = player.yRotO;
        body.xRotO = player.xRotO;
        body.yHeadRot = player.yHeadRot;
        body.yHeadRotO = player.yHeadRotO;
        body.yBodyRot = player.yBodyRot;
        body.yBodyRotO = player.yBodyRotO;
        body.setPose(player.getPose());
        body.setSprinting(player.isSprinting());
        body.setShiftKeyDown(player.isShiftKeyDown());
        body.setHealth(player.getHealth());
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            body.setItemSlot(slot, player.getItemBySlot(slot).copy());
        }
    }

    private void removeBody() {
        if (body != null && mc.level != null) {
            mc.level.removeEntity(body.getId(), RemovalReason.DISCARDED);
        }
        body = null;
    }

    public static boolean shouldSuppressPlayerInput() {
        return isRunning() && !INSTANCE.playerControl.getValue();
    }

    public static boolean isBodyEntity(Entity entity) {
        return INSTANCE != null && entity != null && entity == INSTANCE.body;
    }

    public static boolean shouldKeepSneaking() {
        return isRunning() && INSTANCE.keepSneaking.getValue();
    }

    public static boolean shouldBlockInteraction() {
        return isRunning() && !INSTANCE.playerControl.getValue() && !INSTANCE.allowInteract.getValue();
    }

    public static boolean shouldPrepareInteraction() {
        return isRunning() && !INSTANCE.playerControl.getValue() && INSTANCE.allowInteract.getValue();
    }

    public static boolean shouldRenderHand() {
        return !isRunning() || INSTANCE.showHand.getValue();
    }

    public static boolean shouldUseFullBrightness() {
        return isRunning() && INSTANCE.fullBrightness.getValue();
    }

    public static boolean shouldHideSubmersionFog() {
        return isRunning() && !INSTANCE.showSubmersionFog.getValue();
    }

    private static boolean isRunning() {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.positionAvailable;
    }
}
