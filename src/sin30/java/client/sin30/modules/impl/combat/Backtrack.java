package client.sin30.modules.impl.combat;

import java.awt.Color;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import client.sin30.event.impl.DisconnectEvent;
import client.sin30.event.impl.EntityRemoveEvent;
import client.sin30.event.impl.ReceivePacketEvent;
import client.sin30.event.impl.RenderEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.modules.impl.combat.antikb.AntiKBMode;
import client.sin30.render.EntityGlowCapture;
import client.sin30.render.GlowBloomShader;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.utils.game.RotationUtil;
import client.sin30.event.EventTarget;

public class Backtrack extends Module {
    public static Backtrack INSTANCE;
    private static final double HOLD_DISTANCE = 3.0;

    public static final class PacketEntry {
        public final Packet<?> packet;
        public final long timestamp;
        public final Vec3 targetPosition;

        public PacketEntry(Packet<?> packet) {
            this(packet, null);
        }

        public PacketEntry(Packet<?> packet, Vec3 targetPosition) {
            this.packet = packet;
            this.timestamp = System.currentTimeMillis();
            this.targetPosition = targetPosition;
        }
    }

    public static final class PositionTracker {
        public final Player player;
        public Vec3 currentPos;
        public Vec3 lastPos;

        public PositionTracker(Player player, Vec3 pos) {
            this.player = player;
            this.currentPos = pos;
            this.lastPos = pos;
        }

        public Vec3 decodeRelativePos(short xa, short ya, short za) {
            double dx = xa / 4096.0;
            double dy = ya / 4096.0;
            double dz = za / 4096.0;
            return this.currentPos.add(dx, dy, dz);
        }

        public void updatePos(Vec3 pos) {
            this.lastPos = this.currentPos;
            this.currentPos = pos;
        }

        public void applyPos() {
            this.lastPos = this.currentPos;
        }

        public Vec3 getInterpolatedPos(float partial) {
            return new Vec3(
                    this.lastPos.x + (this.currentPos.x - this.lastPos.x) * partial,
                    this.lastPos.y + (this.currentPos.y - this.lastPos.y) * partial,
                    this.lastPos.z + (this.currentPos.z - this.lastPos.z) * partial);
        }
    }

    private final NumberSetting minRange = new NumberSetting("Min Range", 3.0, 1.0, 6.0, 0.1);
    private final NumberSetting maxRange = new NumberSetting("Max Range", 15.0, 1.0, 15.0, 0.1);
    private final NumberSetting minDelay = new NumberSetting("Min Delay", 50.0, 0.0, 1000.0, 10.0);
    private final NumberSetting maxDelay = new NumberSetting("Max Delay", 200.0, 0.0, 1000.0, 10.0);
    private final NumberSetting chance = new NumberSetting("Chance", 100.0, 5.0, 100.0, 1.0);
    private final BooleanSetting resetOnVelocity = new BooleanSetting("Reset On Velocity", true);
    private final BooleanSetting render = new BooleanSetting("Render", true);
    private final ConcurrentLinkedQueue<PacketEntry> packetQueue = new ConcurrentLinkedQueue<>();
    private volatile PositionTracker positionTracker;
    private volatile boolean isBacktrackingActive;
    private volatile boolean raytraceSuspended;
    private volatile long activeDelayMs;
    private final EntityGlowCapture glowCapture = new EntityGlowCapture();
    private final GlowBloomShader bloomShader = new GlowBloomShader();

    public Backtrack() {
        super("Backtrack", Category.COMBAT);
        INSTANCE = this;
        this.resetActiveDelay();
    }

    public boolean isBlinking() {
        return !this.raytraceSuspended && this.isBacktrackingActive;
    }

    @Override
    public void onEnable() {
        this.positionTracker = null;
        this.isBacktrackingActive = false;
        this.packetQueue.clear();
        this.resetActiveDelay();
    }

    @Override
    public void onDisable() {
        this.positionTracker = null;
        this.releasePackets();
        this.resetActiveDelay();
        this.glowCapture.close();
        this.bloomShader.close();
    }

    @EventTarget
    public void onTick(TickEvent event) {
        if (this.raytraceSuspended) return;
        if (mc.player == null || mc.level == null) {
            this.positionTracker = null;
            this.releasePackets();
            return;
        }
        if (this.positionTracker == null) {
            this.releasePackets();
            return;
        }
        if (!this.positionTracker.player.isAlive() || this.positionTracker.player.isRemoved()) {
            this.positionTracker = null;
            this.releasePackets();
            return;
        }
        if (this.resetOnVelocity.getValue() && this.isAntiKBActive()) {
            this.positionTracker = null;
            this.releasePackets();
            return;
        }
        this.positionTracker.applyPos();
        if (this.isBacktrackingActive) {
            this.checkBacktrackRange(this.positionTracker);
            this.processQueue();
        }
    }

    @EventTarget
    public void onEntityRemove(EntityRemoveEvent event) {
        if (this.raytraceSuspended) return;
        if (event.dead()) return;
        if (event.entity() instanceof Player player) {
            if (Math.random() <= this.chance.getValue().doubleValue() / 100.0) {
                if (this.resetOnVelocity.getValue() && this.isAntiKBActive()) return;
                if (this.positionTracker == null) {
                    this.releasePackets();
                    this.positionTracker = new PositionTracker(player, player.position());
                    this.resetActiveDelay();
                }
            } else {
                this.positionTracker = null;
            }
        }
    }

    @EventTarget(value = 1)
    public void onReceivePacket(ReceivePacketEvent event) {
        if (this.raytraceSuspended) return;
        if (client.sin30.network.PacketHandlerUtil.mustBypassCombatBuffer(event.getPacket())) {
            this.onDisconnect(null);
            return;
        }
        PositionTracker tracker = this.positionTracker;
        if (tracker == null) return;
        if (mc.player == null || mc.level == null) return;
        if (event.isCancelled()) return;
        Packet<ClientGamePacketListener> packet = event.getPacket();
        Vec3 targetPosition = null;
        if (packet instanceof ClientboundMoveEntityPacket move && move.hasPosition()) {
            Entity entity = move.getEntity(mc.level);
            if (entity != null && entity.getId() == tracker.player.getId()) {
                Vec3 pos = tracker.decodeRelativePos(move.getXa(), move.getYa(), move.getZa());
                tracker.currentPos = pos;
                targetPosition = pos;
                this.checkBacktrackRange(tracker);
            }
        } else if (packet instanceof ClientboundTeleportEntityPacket tp) {
            if (tp.getId() == tracker.player.getId()) {
                Vec3 pos = new Vec3(tp.getX(), tp.getY(), tp.getZ());
                tracker.updatePos(pos);
                tracker.currentPos = pos;
                targetPosition = pos;
                this.checkBacktrackRange(tracker);
            }
        } else if (packet instanceof ClientboundRemoveEntitiesPacket remove) {
            if (remove.getEntityIds().contains(tracker.player.getId())) {
                this.positionTracker = null;
                this.releasePackets();
                return;
            }
        } else if (packet instanceof ClientboundPlayerPositionPacket) {
            this.positionTracker = null;
            this.releasePackets();
            return;
        }
        if (this.isBacktrackingActive) {
            if (this.resetOnVelocity.getValue()
                    && packet instanceof ClientboundSetEntityMotionPacket motion) {
                if (mc.player != null && motion.getId() == mc.player.getId()) {
                    this.positionTracker = null;
                    this.releasePackets();
                    return;
                }
            }
            this.packetQueue.add(new PacketEntry(packet, targetPosition));
            event.setCancelled(true);
        }
    }

    @EventTarget
    public void onRender(RenderEvent renderEvent) {
        if (this.raytraceSuspended) return;
        if (!(Boolean) this.render.getValue()) return;
        if (!this.isBacktrackingActive) return;
        PositionTracker tracker = this.positionTracker;
        if (tracker == null) return;
        if (mc.player == null || mc.gameRenderer == null) return;
        int rendered = this.glowCapture.capture(renderEvent.poseStack(), renderEvent.partialTick(),
                List.of(tracker.player), entity -> entity == tracker.player, entity -> Color.WHITE,
                entity -> tracker.getInterpolatedPos(renderEvent.partialTick()));
        if (rendered > 0 && this.glowCapture.isReady()) {
            this.bloomShader.render(this.glowCapture.getTextureId(), this.glowCapture.getWidth(),
                    this.glowCapture.getHeight(), 14.0f, 2.0f, 1.35f);
        }
    }

    @EventTarget
    public void onDisconnect(DisconnectEvent event) {
        this.positionTracker = null;
        this.isBacktrackingActive = false;
        this.packetQueue.clear();
        this.resetActiveDelay();
    }

    @EventTarget
    public void onWorldChange(client.sin30.event.impl.WorldChangeEvent event) {
        this.onDisconnect(null);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void handlePacket(Packet packet, PacketListener listener) {
        packet.handle(listener);
    }

    private void processQueue() {
        long now = System.currentTimeMillis();
        boolean extendDelay = false;
        while (!this.packetQueue.isEmpty()) {
            PacketEntry entry = this.packetQueue.peek();
            long ageMs = Math.max(0L, now - entry.timestamp);
            boolean atMaximumDelay = this.activeDelayMs >= this.configuredMaxDelayMs();
            double candidateDistance = Double.NaN;
            if (entry.targetPosition != null && this.positionTracker != null) {
                candidateDistance = this.distanceToPosition(entry.targetPosition, this.positionTracker);
            }
            if (!this.canReleaseEntry(entry, candidateDistance, ageMs, atMaximumDelay)) break;
            if (entry.targetPosition != null
                    && !atMaximumDelay
                    && candidateDistance <= HOLD_DISTANCE
                    && this.isDelayNearExpiry(ageMs)) {
                extendDelay = true;
            }
            this.packetQueue.poll();
            try {
                if (mc.getConnection() == null) continue;
                handlePacket(entry.packet, mc.getConnection());
            } catch (Exception ignored) {
            }
        }
        if (extendDelay) this.extendActiveDelay();
        if (this.packetQueue.isEmpty()) {
            this.positionTracker = null;
            this.isBacktrackingActive = false;
        }
    }

    public boolean isActive() {
        return !this.raytraceSuspended && this.isBacktrackingActive && !this.packetQueue.isEmpty();
    }

    public boolean isBacktracking() {
        return !this.raytraceSuspended && this.isBacktrackingActive;
    }

    public void setRaytraceSuspended(boolean suspended) {
        if (this.raytraceSuspended == suspended) return;
        if (suspended) {
            this.positionTracker = null;
            this.releasePackets();
        }
        this.raytraceSuspended = suspended;
    }

    public boolean isRaytraceSuspended() {
        return this.raytraceSuspended;
    }

    private boolean isAntiKBActive() {
        return AntiKB.INSTANCE != null && AntiKB.INSTANCE.isActive();
    }

    private void checkBacktrackRange(PositionTracker tracker) {
        if (tracker == null || mc.player == null) return;
        double distance = this.distanceToPosition(tracker.currentPos, tracker);
        double backtrackedDistance = this.distanceToPosition(tracker.player.position(), tracker);
        if (actualPositionIsCloser(distance, backtrackedDistance)) {
            this.positionTracker = null;
            this.releasePackets();
            return;
        }
        double maxRangeValue = this.maxRange.getValue().doubleValue();
        if (distance > maxRangeValue) {
            this.positionTracker = null;
            this.releasePackets();
            this.resetActiveDelay();
            return;
        }
        if (!this.isBacktrackingActive) {
            double visibleDistance = this.distanceToPosition(tracker.player.position(), tracker);
            if (visibleDistance <= HOLD_DISTANCE
                    && distance >= this.minRange.getValue().doubleValue()) {
                this.isBacktrackingActive = true;
            }
        }
    }

    private double distanceToPosition(Vec3 position, PositionTracker tracker) {
        Vec3 eye = mc.player.getEyePosition();
        double halfWidth = tracker.player.getBbWidth() / 2.0;
        AABB box = new AABB(
                position.x - halfWidth, position.y, position.z - halfWidth,
                position.x + halfWidth, position.y + tracker.player.getBbHeight(), position.z + halfWidth);
        return eye.distanceTo(RotationUtil.closestPoint(eye, box));
    }

    private void resetActiveDelay() {
        this.activeDelayMs = this.configuredMinDelayMs();
    }

    private long configuredMinDelayMs() {
        return Math.max(0L, this.minDelay.getValue().longValue());
    }

    private long configuredMaxDelayMs() {
        return Math.max(this.configuredMinDelayMs(), this.maxDelay.getValue().longValue());
    }

    private boolean isDelayNearExpiry(long ageMs) {
        return this.activeDelayMs - ageMs <= delayNearExpiryWindow(this.activeDelayMs);
    }

    private void extendActiveDelay() {
        long maxDelayMs = this.configuredMaxDelayMs();
        this.activeDelayMs = Math.min(maxDelayMs,
                this.activeDelayMs + delayExtensionStep(this.activeDelayMs, maxDelayMs));
    }

    static long delayExtensionStep(long currentDelayMs, long maxDelayMs) {
        long remaining = Math.max(0L, maxDelayMs - currentDelayMs);
        return Math.max(1L, remaining / 4L);
    }

    static long delayNearExpiryWindow(long delayMs) {
        return Math.max(10L, Math.min(50L, Math.max(1L, delayMs / 4L)));
    }

    static boolean canReleaseTargetPosition(double candidateDistance, long ageMs,
                                             long delayMs, boolean atMaximumDelay) {
        if (atMaximumDelay || ageMs >= delayMs) return true;
        return candidateDistance <= HOLD_DISTANCE;
    }

    static boolean actualPositionIsCloser(double actualDistance, double backtrackedDistance) {
        return actualDistance + 1.0E-6 < backtrackedDistance;
    }

    private boolean canReleaseEntry(PacketEntry entry, double candidateDistance,
                                    long ageMs, boolean atMaximumDelay) {
        if (entry.targetPosition == null || this.positionTracker == null) {
            return ageMs >= this.activeDelayMs;
        }
        return canReleaseTargetPosition(candidateDistance, ageMs,
                this.activeDelayMs, atMaximumDelay);
    }

    private void releasePackets() {
        if (this.isBacktrackingActive) {
            this.isBacktrackingActive = false;
            while (!this.packetQueue.isEmpty()) {
                PacketEntry entry = this.packetQueue.poll();
                try {
                    if (mc.getConnection() == null) continue;
                    handlePacket(entry.packet, mc.getConnection());
                } catch (Exception ignored) {
                }
            }
        }
        this.packetQueue.clear();
        this.resetActiveDelay();
    }
}
