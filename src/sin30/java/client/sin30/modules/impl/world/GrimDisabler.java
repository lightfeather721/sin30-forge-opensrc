package client.sin30.modules.impl.world;

import client.sin30.Sin30Client;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.DisconnectEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.event.impl.WorldChangeEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.utils.game.ReachPredictionHold;
import client.sin30.utils.misc.PacketUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.concurrent.Callable;

/** Real-correction acknowledgement holder, without the visual range/body renderers. */
public final class GrimDisabler extends Module {
    public static GrimDisabler INSTANCE;
    public final BooleanSetting ignoreSubsequentPositions = new BooleanSetting("Ignore Subsequent Positions", false) {
        @Override public void onChanged(Boolean previous, Boolean current) {
            if (Boolean.TRUE.equals(previous) && Boolean.FALSE.equals(current)) flushIgnoredPositionConfirmations();
        }
    };
    private final ConfirmationHold confirmations = new ConfirmationHold();
    private final ReachPredictionHold predictions = new ReachPredictionHold(
            () -> isEnabled() && confirmations.heldId() != null);
    /** Blocks that changed from air to a block after the disabler was triggered. */
    private final Set<BlockPos> addedBlocks = new LinkedHashSet<>();
    private ClientLevel addedBlocksLevel;
    private boolean trackingAddedBlocks;
    private Vec3 correctionPosition;

    public GrimDisabler() { super("GrimDisabler", Category.WORLD); INSTANCE = this; }
    public ConfirmationHold getConfirmationHold() { return confirmations; }
    public ReachPredictionHold getPredictions() { return predictions; }
    public record Status(boolean triggered, double originDistance) { }
    public synchronized Status statusCard() {
        if (!isEnabled() || mc == null || mc.player == null || mc.level == null) return null;
        boolean triggered = confirmations.heldId() != null && correctionPosition != null;
        return new Status(triggered, triggered ? mc.player.position().distanceTo(correctionPosition) : 0);
    }

    /** Snapshot used by BedESP's red warning fill. */
    public synchronized List<BlockPos> addedBlocks() {
        if (!trackingAddedBlocks || addedBlocksLevel == null || mc == null || mc.level != addedBlocksLevel) {
            return List.of();
        }
        return List.copyOf(addedBlocks);
    }

    public static List<BlockPos> restrictedBlocks() {
        return INSTANCE == null ? List.of() : INSTANCE.addedBlocks();
    }

    @Override protected synchronized void onEnable() { clearConnectionState(); }
    @Override protected synchronized void onDisable() {
        if (mc != null && mc.player != null && mc.getConnection() != null) {
            var replies = confirmations.releaseReplies(true, mc.player.position(), mc.player.getYRot(), mc.player.getXRot());
            confirmations.clear();
            sendPositionReplies(replies);
        } else confirmations.clear();
        predictions.finish(true);
        correctionPosition = null;
        clearAddedBlocks();
    }

    @EventTarget public void onTick(TickEvent event) {
        predictions.tick();
        flushIgnoredPositionConfirmations();
    }

    public static boolean canPositionTrigger(ClientboundPlayerPositionPacket packet) {
        return packet != null && packet.getId() >= 0;
    }
    public static boolean shouldCancelIncoming(ClientboundPlayerPositionPacket packet) {
        return INSTANCE != null && INSTANCE.observeCorrection(packet);
    }
    public static boolean shouldIgnoreIncomingPosition(ClientboundPlayerPositionPacket packet) {
        return INSTANCE != null && INSTANCE.shouldIgnorePosition(packet);
    }
    public static void recordIgnoredIncomingPosition(ClientboundPlayerPositionPacket packet) {
        if (INSTANCE != null) INSTANCE.rememberIgnoredPosition(packet);
    }
    private synchronized boolean shouldIgnorePosition(ClientboundPlayerPositionPacket packet) {
        return packet != null && isEnabled() && ignoreSubsequentPositions.getValue() && confirmations.heldId() != null;
    }
    private synchronized void rememberIgnoredPosition(ClientboundPlayerPositionPacket packet) {
        if (!shouldIgnorePosition(packet)) return;
        if (mc != null && mc.player != null) {
            confirmations.rememberIgnored(packet, mc.player.position(), mc.player.getYRot(), mc.player.getXRot());
        } else confirmations.rememberIgnored(packet);
    }
    public synchronized boolean observeCorrection(ClientboundPlayerPositionPacket packet) {
        if (packet == null || !isEnabled()) return false;
        if (shouldIgnorePosition(packet)) return true;
        if (!canPositionTrigger(packet)) return false;
        if (mc != null && mc.player != null) {
            confirmations.observe(packet, mc.player.position(), mc.player.getYRot(), mc.player.getXRot());
        } else confirmations.observe(packet);
        return false;
    }
    public static boolean shouldCancelOutgoing(Packet<?> packet) {
        return INSTANCE != null && INSTANCE.interceptConfirmation(packet);
    }
    public synchronized boolean interceptConfirmation(Packet<?> packet) {
        if (!isEnabled() || !confirmations.capture(packet)) return false;
        if (mc != null && mc.player != null) correctionPosition = mc.player.position();
        startAddedBlockTracking();
        var client = Sin30Client.getInstance();
        if (client != null && client.getNotificationManager() != null) {
            client.getNotificationManager().pushStatus("GrimDisabler", "Successfully", 0x76C64B);
        }
        return true;
    }
    private synchronized void flushIgnoredPositionConfirmations() {
        if (!isEnabled() || ignoreSubsequentPositions.getValue() || mc == null || mc.player == null || mc.getConnection() == null) return;
        sendPositionReplies(confirmations.releaseReplies(false, mc.player.position(), mc.player.getYRot(), mc.player.getXRot()));
    }
    private void sendPositionReplies(List<Packet<ServerGamePacketListener>> replies) {
        for (var packet : replies) PacketUtil.sendQueued(packet);
    }
    public synchronized void clearConnectionState() {
        predictions.finish(false);
        confirmations.clear();
        correctionPosition = null;
        clearAddedBlocks();
    }
    @EventTarget public void onWorldChange(WorldChangeEvent event) { clearConnectionState(); }
    @EventTarget public void onDisconnect(DisconnectEvent event) { clearConnectionState(); }

    public static boolean tryPlaceGhost(LocalPlayer player, InteractionHand hand, Callable<?> action) throws Exception {
        return INSTANCE != null && INSTANCE.predictions.placeGhost(player, hand, action);
    }
    public static boolean tryBreakGhost(Callable<?> action) throws Exception {
        return INSTANCE != null && INSTANCE.predictions.breakGhost(action);
    }
    public static void recordGhostBlockChange(ClientLevel level, BlockPos pos, BlockState state) {
        if (INSTANCE != null) {
            INSTANCE.recordAddedBlock(level, pos, state);
            INSTANCE.predictions.recordGhostBlockChange(level, pos, state);
        }
    }
    public static boolean updateGhostServerState(ClientLevel level, BlockPos pos, BlockState state) {
        if (INSTANCE == null) return false;
        INSTANCE.recordAddedBlock(level, pos, state);
        return INSTANCE.predictions.updateGhostServerState(level, pos, state);
    }
    public static boolean holdGhostPrediction(ClientLevel level, BlockPos pos) {
        return INSTANCE != null && INSTANCE.predictions.holdGhostPrediction(level, pos);
    }
    public static void forgetGhostChunk(ClientLevel level, ChunkPos chunk) {
        if (INSTANCE != null) {
            INSTANCE.forgetAddedChunk(level, chunk);
            INSTANCE.predictions.forgetGhostChunk(level, chunk);
        }
    }
    public static boolean holdWorldSyncPing(ClientboundPingPacket packet) {
        return INSTANCE != null && packet != null && INSTANCE.predictions.captureWorldSyncPing(packet);
    }
    public static void onPositionApplied() {
        if (INSTANCE != null) INSTANCE.predictions.onPositionApplied();
    }

    private synchronized void startAddedBlockTracking() {
        addedBlocks.clear();
        addedBlocksLevel = mc == null ? null : mc.level;
        trackingAddedBlocks = addedBlocksLevel != null;
    }

    private synchronized void clearAddedBlocks() {
        addedBlocks.clear();
        addedBlocksLevel = null;
        trackingAddedBlocks = false;
    }

    private synchronized void recordAddedBlock(ClientLevel level, BlockPos pos, BlockState state) {
        if (!trackingAddedBlocks || !isEnabled() || level == null || level != addedBlocksLevel
                || pos == null || state == null) return;
        // The local placement wrapper creates a predicted block here.  It is
        // already owned by the player and must not become a warning marker.
        if (predictions.isPredictingPlacement(level)) return;
        BlockPos immutable = pos.immutable();
        if (state.isAir()) {
            addedBlocks.remove(immutable);
            return;
        }
        // ClientLevelPatch calls this before vanilla mutates the state, so this
        // comparison distinguishes a newly added block from an update to one
        // that was already present in the loaded world.
        if (level.getBlockState(pos).isAir()) addedBlocks.add(immutable);
    }

    private synchronized void forgetAddedChunk(ClientLevel level, ChunkPos chunk) {
        if (!trackingAddedBlocks || level != addedBlocksLevel || chunk == null) return;
        addedBlocks.removeIf(pos -> (pos.getX() >> 4) == chunk.x && (pos.getZ() >> 4) == chunk.z);
    }

    /** Original acknowledgement-only mechanism. */
    public static final class ConfirmationHold {
        private Integer pending;
        private PositionReply pendingReply;
        private ServerboundAcceptTeleportationPacket held;
        private PositionReply heldReply;
        private final ArrayDeque<PositionReply> ignored = new ArrayDeque<>();
        private final Set<Integer> acknowledgedPositiveIds = new HashSet<>();
        private long serial;

        public synchronized void observe(ClientboundPlayerPositionPacket correction) {
            this.observe(correction, Vec3.ZERO, 0.0f, 0.0f);
        }

        public synchronized void observe(ClientboundPlayerPositionPacket correction,
                                         Vec3 position, float yaw, float pitch) {
            if (correction != null && correction.getId() >= 0) {
                pending = correction.getId();
                pendingReply = PositionReply.from(correction, position, yaw, pitch);
            }
        }

        public synchronized boolean capture(Packet<?> packet) {
            if (!(packet instanceof ServerboundAcceptTeleportationPacket confirmation)
                    || pending == null || confirmation.getId() != pending) return false;
            held = confirmation;
            heldReply = pendingReply;
            acknowledgedPositiveIds.remove(confirmation.getId());
            pending = null;
            pendingReply = null;
            serial++;
            return true;
        }

        public synchronized void rememberIgnored(ClientboundPlayerPositionPacket correction) {
            this.rememberIgnored(correction, Vec3.ZERO, 0.0f, 0.0f);
        }

        public synchronized void rememberIgnored(ClientboundPlayerPositionPacket correction,
                                                 Vec3 position, float yaw, float pitch) {
            // ReachD eligibility excludes negative setback IDs, but vanilla
            // still acknowledges every Position packet by its ID.
            if (correction != null) ignored.addLast(PositionReply.from(correction, position, yaw, pitch));
        }

        public synchronized List<Packet<ServerGamePacketListener>> releaseReplies(
                boolean includeHeld, Vec3 stayPosition, float yaw, float pitch) {
            List<Packet<ServerGamePacketListener>> result = new ArrayList<>();
            if (includeHeld && heldReply != null
                    && !acknowledgedPositiveIds.contains(heldReply.id())) {
                // Vanilla already applied this correction before its ACK was held.
                // Replaying the origin here would submit a stale movement after TP.
                this.appendReply(result, heldReply, false);
            }
            while (!ignored.isEmpty()) this.appendReply(result, ignored.removeFirst(), true);
            if (!result.isEmpty()) {
                // LocalPlayer may have already advanced its sent-position cache
                // while the server was still ignoring movement pending teleport.
                result.add(new ServerboundMovePlayerPacket.PosRot(stayPosition.x, stayPosition.y,
                        stayPosition.z, yaw, pitch, false));
            }
            return result;
        }

        private void appendReply(List<Packet<ServerGamePacketListener>> packets, PositionReply reply,
                                 boolean echo) {
            // A duplicate of the latest positive ACK disconnects vanilla after
            // awaitingPositionFromClient was cleared by the first ACK.
            if (reply.id() < 0 || acknowledgedPositiveIds.add(reply.id())) {
                packets.add(new ServerboundAcceptTeleportationPacket(reply.id()));
            }
            if (echo) {
                packets.add(new ServerboundMovePlayerPacket.PosRot(reply.position().x, reply.position().y,
                        reply.position().z, reply.yaw(), reply.pitch(), false));
            }
        }

        public synchronized int ignoredCount() {
            return ignored.size();
        }

        public synchronized Integer pendingId() { return pending; }
        public synchronized Integer heldId() { return held == null ? null : held.getId(); }
        public synchronized long serial() { return serial; }

        public synchronized boolean hasFresh(int id, long baseline) {
            return serial > baseline && Integer.valueOf(id).equals(heldId());
        }

        public synchronized ServerboundAcceptTeleportationPacket release() {
            ServerboundAcceptTeleportationPacket result = held;
            clear();
            return result;
        }

        public synchronized void clear() {
            pending = null;
            pendingReply = null;
            held = null;
            heldReply = null;
            ignored.clear();
            acknowledgedPositiveIds.clear();
            // Keep the serial monotonic across cycles and enable/disable.
        }

        private record PositionReply(int id, Vec3 position, float yaw, float pitch) {
            static PositionReply from(ClientboundPlayerPositionPacket packet,
                                      Vec3 position, float yaw, float pitch) {
                Set<RelativeMovement> relative = packet.getRelativeArguments();
                return new PositionReply(packet.getId(), new Vec3(
                        packet.getX() + (relative.contains(RelativeMovement.X) ? position.x : 0.0),
                        packet.getY() + (relative.contains(RelativeMovement.Y) ? position.y : 0.0),
                        packet.getZ() + (relative.contains(RelativeMovement.Z) ? position.z : 0.0)),
                        packet.getYRot() + (relative.contains(RelativeMovement.Y_ROT) ? yaw : 0.0f),
                        packet.getXRot() + (relative.contains(RelativeMovement.X_ROT) ? pitch : 0.0f));
            }
        }
    }

}
