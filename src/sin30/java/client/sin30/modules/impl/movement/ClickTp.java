/*
 * ClickTP built on the shared segmented movement API.
 */
package client.sin30.modules.impl.movement;

import java.text.DecimalFormat;
import java.util.List;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.DisconnectEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.event.impl.WorldChangeEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.utils.game.ClickTeleportPathPlanner;
import client.sin30.utils.misc.ChatUtil;
import client.sin30.utils.misc.PacketUtil;

public final class ClickTp extends Module {
    public static ClickTp INSTANCE;

    /** Result of one bounded teleport segment sent by this module. */
    public record SegmentResult(Vec3 position, int packetCount) {}

    private final BooleanSetting allFullPacket = new BooleanSetting("AllFullPacket", false);
    private final BooleanSetting paperBypass = new BooleanSetting("PaperBypass", false);
    public final BooleanSetting highTp = new BooleanSetting("HighTP", false);
    public final NumberSetting highTpAmount = new NumberSetting("HighTPAmount", 200.0F, 0.0F, 500.0F, 1.0F);
    private final ModeSetting groundMode = new ModeSetting("GroundMode", "True", "False", "Correct")
            .withDefault("Correct");
    private final BooleanSetting resetMotion = new BooleanSetting("ResetMotion", true);
    private final NumberSetting functionAfterServerTeleport = new NumberSetting(
            "FunctionAfterTeleports", 0, 0, 5, 1);
    private final BooleanSetting withDisabler = new BooleanSetting("WithDisablerOnWait", false);
    private final BooleanSetting segmentedTp = new BooleanSetting("Segmented TP", true);
    private final NumberSetting tpDistancePerTick = new NumberSetting(
            "TP Distance Per Tick", 20.0, 5.0, 100.0, 1.0, () -> this.segmentedTp.getValue());

    private final DecimalFormat decimalFormat = new DecimalFormat("##0.000");
    private Vec3 indicatedTeleport;
    private int teleportsToWait;
    private boolean disablerEnabledByTeleport;
    private ClickTpSupport waitingSupport;
    private Vec3 segmentTarget;
    private ClientPacketListener segmentConnection;
    private ClientLevel segmentLevel;
    private LocalPlayer segmentPlayer;
    private List<Vec3> segmentWaypoints = List.of();
    private int segmentWaypointIndex;
    private Vec3 failedRouteTarget;
    private long failedRouteRetryAt;
    private Vec3 lockedTarget;
    private ClientPacketListener targetConnection;
    private ClientLevel targetLevel;
    private LocalPlayer targetPlayer;

    public ClickTp() {
        super("ClickTP", Category.MOVEMENT);
        INSTANCE = this;
    }

    public static boolean isClickTeleportActive() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    /** Shared attack entry for physical clicks and AutoClicker's synthetic clicks. */
    public boolean handleAttackClick() {
        if (!this.isEnabled() || mc == null || mc.player == null || mc.level == null
                || mc.getConnection() == null || mc.screen != null) return false;
        Vec3 target = this.lockedTargetForCurrentSession();
        if (target != null) this.indicateTeleport(target.x, target.y, target.z);
        return true;
    }

    public synchronized boolean onPhysicalMouse(long window, int button, int action) {
        if (!this.isEnabled() || mc == null || mc.player == null || mc.level == null
                || mc.getConnection() == null || mc.screen != null
                || window != mc.getWindow().getWindow() || button != GLFW.GLFW_MOUSE_BUTTON_RIGHT) return false;
        mc.options.keyUse.setDown(false);
        if (action != GLFW.GLFW_PRESS) return true;
        Vec3 target = this.traceBlockTop();
        if (target == null) {
            ChatUtil.print(false, "[sin30°] ClickTP: aim at a loaded block with clear standing space above it.");
            return true;
        }
        this.clearPendingTeleport();
        this.lockedTarget = target;
        this.targetConnection = mc.getConnection();
        this.targetLevel = mc.level;
        this.targetPlayer = mc.player;
        ChatUtil.print(false, String.format(java.util.Locale.ROOT,
                "[sin30°] ClickTP: target locked at %.3f, %.3f, %.3f", target.x, target.y, target.z));
        return true;
    }

    private Vec3 lockedTargetForCurrentSession() {
        if (this.lockedTarget == null) return null;
        if (mc == null || mc.player == null || mc.player != this.targetPlayer
                || mc.level != this.targetLevel || mc.getConnection() != this.targetConnection) {
            this.clearPendingTeleport();
            return null;
        }
        return this.lockedTarget;
    }

    private Vec3 traceBlockTop() {
        if (mc.gameRenderer == null) return null;
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 start = camera.getPosition();
        Vec3 direction = Vec3.directionFromRotation(camera.getXRot(), camera.getYRot());
        double range = Math.min(512.0, Math.max(16.0, mc.options.getEffectiveRenderDistance() * 16.0));
        BlockHitResult hit = mc.level.clip(new ClipContext(start, start.add(direction.scale(range)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos block = hit.getBlockPos();
        if (!mc.level.hasChunkAt(block) || !mc.level.getWorldBorder().isWithinBounds(block)) return null;
        Vec3 target = blockTopTarget(block, mc.level.getBlockState(block).getCollisionShape(mc.level, block));
        if (target == null) return null;
        AABB standing = mc.player.getDimensions(Pose.STANDING).makeBoundingBox(target);
        if (standing.maxY > mc.level.getMaxBuildHeight()
                || !mc.level.noCollision(mc.player, standing.deflate(1.0E-7))) return null;
        return target;
    }

    private static Vec3 blockTopTarget(BlockPos block, VoxelShape collision) {
        double top = Double.NEGATIVE_INFINITY;
        for (AABB part : collision.toAabbs()) {
            if (part.minX <= 0.5 && part.maxX >= 0.5 && part.minZ <= 0.5 && part.maxZ >= 0.5) {
                top = Math.max(top, part.maxY);
            }
        }
        return Double.isFinite(top)
                ? new Vec3(block.getX() + 0.5, block.getY() + top, block.getZ() + 0.5) : null;
    }

    @Override
    protected void onDisable() {
        this.clearPendingTeleport();
    }

    private synchronized void clearPendingTeleport() {
        this.indicatedTeleport = null;
        this.teleportsToWait = 0;
        this.clearSegmentTarget();
        this.failedRouteTarget = null;
        this.failedRouteRetryAt = 0;
        this.lockedTarget = null;
        this.targetConnection = null;
        this.targetLevel = null;
        this.targetPlayer = null;
        this.disableWaitingDisabler();
    }

    private void clearSegmentTarget() {
        this.segmentTarget = null;
        this.segmentConnection = null;
        this.segmentLevel = null;
        this.segmentPlayer = null;
        this.segmentWaypoints = List.of();
        this.segmentWaypointIndex = 0;
    }

    @EventTarget
    public synchronized void onTick(TickEvent event) {
        if (!this.isEnabled()) return;
        if (this.lockedTarget != null && this.lockedTargetForCurrentSession() == null) return;
        if (this.segmentTarget == null) return;
        if (mc == null || mc.player == null || mc.player != this.segmentPlayer
                || mc.level != this.segmentLevel || mc.getConnection() != this.segmentConnection) {
            this.clearPendingTeleport();
            return;
        }
        if (mc.player.getVehicle() != null) {
            this.stopRoute("dismount before using ClickTP.");
            return;
        }
        Vec3 target = this.segmentTarget;
        Vec3 from = mc.player.position();
        while (this.segmentWaypointIndex < this.segmentWaypoints.size()
                && from.distanceToSqr(this.segmentWaypoints.get(this.segmentWaypointIndex)) <= 1.0E-14) {
            ++this.segmentWaypointIndex;
        }
        if (this.segmentWaypointIndex >= this.segmentWaypoints.size()) {
            this.clearSegmentTarget();
            return;
        }
        Vec3 waypoint = this.segmentWaypoints.get(this.segmentWaypointIndex);
        double distance = this.segmentedTp.getValue() ? this.segmentDistance() : Double.MAX_VALUE;
        Vec3 next = nextSegment(from, waypoint, distance);
        if (next == null || !ClickTeleportPathPlanner.canTravel(
                ClickTeleportPathPlanner.world(mc.level, mc.player), this.routeBody(), from, next)) {
            this.stopRoute("route blocked or outside loaded terrain; movement stopped.");
            return;
        }
        SegmentResult result = this.teleportSegment(from, waypoint, distance);
        if (result.packetCount() == 0) {
            this.clearSegmentTarget();
        } else if (result.position().distanceToSqr(target) <= 1.0E-14) {
            this.clearSegmentTarget();
            ChatUtil.print(false, String.format(java.util.Locale.ROOT,
                    "[sin30°] Teleported to %.3f, %.3f, %.3f", target.x, target.y, target.z));
        } else if (result.position().distanceToSqr(waypoint) <= 1.0E-14) {
            ++this.segmentWaypointIndex;
        }
    }

    private AABB routeBody() {
        return mc.player.getDimensions(Pose.STANDING).makeBoundingBox(Vec3.ZERO);
    }

    private void stopRoute(String reason) {
        this.failedRouteTarget = this.segmentTarget;
        this.failedRouteRetryAt = System.nanoTime() + 1_000_000_000L;
        this.clearSegmentTarget();
        ChatUtil.print(false, "[sin30°] ClickTP: " + reason);
    }

    @EventTarget
    public void onDisconnect(DisconnectEvent event) {
        this.clearPendingTeleport();
    }

    @EventTarget
    public void onWorldChange(WorldChangeEvent event) {
        this.clearPendingTeleport();
    }

    private double segmentDistance() {
        double distance = this.tpDistancePerTick.getValue().doubleValue();
        return Double.isFinite(distance) ? Math.max(5.0, Math.min(100.0, distance)) : 20.0;
    }

    /** Sets the destination used by the sin30 command flow. */
    public synchronized void indicateTeleport(double x, double y, double z) {
        int wait = this.functionAfterServerTeleport.getValue().intValue();
        if (wait == 0) {
            this.teleport(x, y, z);
            return;
        }

        this.indicatedTeleport = new Vec3(x, y, z);
        this.teleportsToWait = wait;
        this.setEnabled(true);
        if (this.teleportsToWait == 1) this.enableWaitingDisabler();
        ChatUtil.print(false, "[sin30°] Teleports left: " + this.teleportsToWait);
    }

    public void indicateTeleport() {
        if (mc != null && mc.player != null) {
            this.indicateTeleport(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        }
    }

    /** Called from the client position packet hook before vanilla applies it. */
    public static boolean handleServerPosition(ClientboundPlayerPositionPacket packet) {
        ClickTp instance = INSTANCE;
        return instance != null && instance.handleServerPositionInternal(packet);
    }

    private synchronized boolean handleServerPositionInternal(ClientboundPlayerPositionPacket packet) {
        if (!this.isEnabled() || this.indicatedTeleport == null || packet == null) return false;
        if (this.teleportsToWait > 1) {
            --this.teleportsToWait;
            ChatUtil.print(false, "[sin30°] Teleports left: " + this.teleportsToWait);
            return false;
        }

        Vec3 target = this.indicatedTeleport;
        if (mc != null && mc.player != null) {
            PacketUtil.sendQueued(new ServerboundMovePlayerPacket.PosRot(
                    packet.getX(), packet.getY(), packet.getZ(),
                    packet.getYRot(), packet.getXRot(), false));
        }
        this.indicatedTeleport = null;
        this.teleport(target.x, target.y, target.z);
        this.disableWaitingDisabler();
        return true;
    }

    /** Queues collision-aware ClickTP transfers; preserves the disabled one-shot API. */
    public synchronized void teleport(double x, double y, double z) {
        if (mc == null || mc.player == null || mc.getConnection() == null) return;
        Vec3 target = new Vec3(x, y, z);
        if (!isFinite(target)) return;
        if (this.isEnabled()) {
            if (mc.level == null) return;
            this.indicatedTeleport = null;
            this.teleportsToWait = 0;
            this.disableWaitingDisabler();
            if (mc.player.position().distanceToSqr(target) <= 1.0E-14) {
                this.clearSegmentTarget();
                return;
            }
            // AutoClicker must not rebuild an in-progress route on every click.
            if (target.equals(this.segmentTarget) && mc.getConnection() == this.segmentConnection
                    && mc.level == this.segmentLevel && mc.player == this.segmentPlayer) return;
            if (target.equals(this.failedRouteTarget) && System.nanoTime() < this.failedRouteRetryAt) return;
            this.clearSegmentTarget();
            this.segmentTarget = target;
            if (mc.player.getVehicle() != null) {
                this.stopRoute("dismount before using ClickTP.");
                return;
            }
            ClickTeleportPathPlanner.Result route = ClickTeleportPathPlanner.plan(
                    ClickTeleportPathPlanner.world(mc.level, mc.player), this.routeBody(),
                    mc.player.position(), target);
            if (route.failure() != ClickTeleportPathPlanner.Failure.NONE || route.waypoints().isEmpty()) {
                this.stopRoute("no route found (" + route.failure() + "); movement stopped.");
                return;
            }
            this.failedRouteTarget = null;
            this.failedRouteRetryAt = 0;
            this.segmentWaypoints = route.waypoints();
            this.segmentWaypointIndex = 0;
            this.segmentConnection = mc.getConnection();
            this.segmentLevel = mc.level;
            this.segmentPlayer = mc.player;
            return;
        }
        this.clearSegmentTarget();
        if (this.paperBypass.getValue()) {
            double deltaX = x - mc.player.getX();
            double deltaY = y - mc.player.getY();
            double deltaZ = z - mc.player.getZ();
            int times = (int)Math.floor((Math.abs(deltaX) + Math.abs(deltaY) + Math.abs(deltaZ)) / 10.0) - 1;
            for (int i = 0; i < times; i++) {
                this.sendTeleportPacket(mc.player.getX(), mc.player.getY(), mc.player.getZ());
            }
        }
        this.sendTeleportPacket(x, y, z);

        Entity entity = mc.player.getVehicle() != null ? mc.player.getVehicle() : mc.player;
        entity.setPos(x, y, z);
        if (this.resetMotion.getValue()) entity.setDeltaMovement(Vec3.ZERO);
        this.indicatedTeleport = null;
        this.teleportsToWait = 0;
        this.disableWaitingDisabler();
        ChatUtil.print(false, String.format(java.util.Locale.ROOT,
                "[sin30°] Teleported to %.3f, %.3f, %.3f", x, y, z));
    }

    private void sendTeleportPacket(double x, double y, double z) {
        if (mc == null || mc.player == null) return;
        boolean onGround = this.groundMode.is("True")
                || (this.groundMode.is("Correct") && mc.player.onGround());
        if (this.allFullPacket.getValue()) {
            PacketUtil.sendQueued(new ServerboundMovePlayerPacket.PosRot(
                    x, y, z, mc.player.getYRot(), mc.player.getXRot(), onGround));
        } else {
            PacketUtil.sendQueued(new ServerboundMovePlayerPacket.Pos(x, y, z, onGround));
        }
    }

    /**
     * Sends one bounded movement segment and updates the local player to the
     * same point. The other movement modules reuse this instead of keeping a
     * second packet format and path implementation.
     */
    public synchronized SegmentResult teleportSegment(Vec3 from, Vec3 to, double maxDistance) {
        if (mc == null || mc.player == null || mc.getConnection() == null) {
            return new SegmentResult(from, 0);
        }
        Vec3 next = nextSegment(from, to, maxDistance);
        if (next == null) return new SegmentResult(from, 0);

        this.sendTeleportPacket(next.x, next.y, next.z);
        Entity entity = mc.player.getVehicle() != null ? mc.player.getVehicle() : mc.player;
        entity.setPos(next.x, next.y, next.z);
        if (this.resetMotion.getValue()) entity.setDeltaMovement(Vec3.ZERO);
        return new SegmentResult(next, 1);
    }

    private static Vec3 nextSegment(Vec3 from, Vec3 to, double maxDistance) {
        if (from == null || to == null || !isFinite(from) || !isFinite(to)
                || !Double.isFinite(maxDistance) || maxDistance <= 0.0) return null;
        Vec3 delta = to.subtract(from);
        double distance = delta.length();
        if (!Double.isFinite(distance)) return null;
        return distance > maxDistance ? from.add(delta.scale(maxDistance / distance)) : to;
    }

    private static boolean isFinite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }

    public BooleanSetting getAllFullPacket() {
        return this.allFullPacket;
    }

    public BooleanSetting getPaperBypass() {
        return this.paperBypass;
    }

    public ModeSetting getGroundMode() {
        return this.groundMode;
    }

    public BooleanSetting getResetMotion() {
        return this.resetMotion;
    }

    public NumberSetting getFunctionAfterServerTeleport() {
        return this.functionAfterServerTeleport;
    }

    public BooleanSetting getWithDisabler() {
        return this.withDisabler;
    }

    private void enableWaitingDisabler() {
        if (!withDisabler.getValue()) return;
        if (waitingSupport == null) waitingSupport = new ClickTpSupport();
        if (!waitingSupport.isEnabled()) { waitingSupport.setEnabled(true); disablerEnabledByTeleport = true; }
    }

    private void disableWaitingDisabler() {
        if (disablerEnabledByTeleport && waitingSupport != null && waitingSupport.isEnabled()) waitingSupport.setEnabled(false);
        disablerEnabledByTeleport = false;
    }
}
