package client.sin30.utils.game;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ServerboundPongPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import client.sin30.ClientBase;
import client.sin30.utils.misc.PacketUtil;

/** Block interaction prediction and world-sync state shared by both ReachD owners. */
public final class ReachPredictionHold extends ClientBase {
    private final BooleanSupplier active;
    private final Map<BlockPos, GhostBlock> ghostBlocks = new LinkedHashMap<>();
    private final Map<Integer, StackRestore> pendingStacks = new LinkedHashMap<>();
    private final ArrayDeque<ServerboundPongPacket> heldWorldPongs = new ArrayDeque<>();
    private long worldSyncHoldStartedNanos;
    private Map<BlockPos, BlockState> changingBlocks;
    private ClientLevel ghostLevel;
    private ClientPacketListener connection;
    private String changingOperation;
    private record GhostBlock(BlockState original, BlockState predicted) {}
    private record StackRestore(LocalPlayer player, ItemStack predicted, ItemStack original) {}

    public ReachPredictionHold(BooleanSupplier active) {
        this.active = active;
    }

    public synchronized boolean placeGhost(LocalPlayer player, InteractionHand hand, Callable<?> action) throws Exception {
        if (!this.canPredict(player)) return false;
        ItemStack stack = player.getItemInHand(hand);
        if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem)) return false;

        int slot = hand == InteractionHand.MAIN_HAND ? player.getInventory().selected : 40;
        ItemStack before = stack.copy();
        this.predictBlocks("placement", () -> {
            try {
                return action.call();
            } finally {
                if (stack.getCount() < before.getCount()) {
                    this.pendingStacks.putIfAbsent(slot, new StackRestore(player, stack, before));
                }
            }
        });
        return true;
    }

    public synchronized boolean breakGhost(Callable<?> action) throws Exception {
        if (!this.canPredict(mc == null ? null : mc.player)) return false;
        this.predictBlocks("mining", action);
        return true;
    }

    private boolean canPredict(LocalPlayer player) {
        return this.active.getAsBoolean() && mc != null && mc.level != null && player != null
                && player == mc.player && player.level() == mc.level;
    }

    private void predictBlocks(String operation, Callable<?> action) throws Exception {
        boolean outermost = this.changingBlocks == null;
        if (outermost) {
            this.ghostLevel = mc.level;
            this.connection = mc.getConnection();
            this.changingBlocks = new LinkedHashMap<>();
            this.changingOperation = operation;
        }
        ClientLevel level = this.ghostLevel;
        Map<BlockPos, BlockState> changed = this.changingBlocks;
        try {
            // Preserve vanilla's interaction packets, mining progress and prediction sequence.
            action.call();
        } finally {
            if (outermost) {
                this.changingBlocks = null;
                this.changingOperation = null;
                if (this.ghostLevel == level) {
                    for (Map.Entry<BlockPos, BlockState> entry : changed.entrySet()) {
                        GhostBlock previous = this.ghostBlocks.get(entry.getKey());
                        BlockState original = previous == null ? entry.getValue() : previous.original();
                        BlockState predicted = level.getBlockState(entry.getKey());
                        if (predicted == original) this.ghostBlocks.remove(entry.getKey());
                        else this.ghostBlocks.put(entry.getKey(), new GhostBlock(original, predicted));
                    }
                    logger.info("GrimDisabler {} predicted: changed={}, retained={}",
                            operation, changed.size(), this.ghostBlocks.size());
                    if (!this.active.getAsBoolean()) this.restoreGhostBlocks();
                }
            }
        }
    }

    private boolean isGhostSession(ClientLevel level) {
        return this.active.getAsBoolean() && mc != null && level == this.ghostLevel
                && mc.getConnection() == this.connection;
    }

    private void restorePendingStacks() {
        if (mc != null && mc.player != null && mc.level == this.ghostLevel
                && mc.getConnection() == this.connection) {
            for (Map.Entry<Integer, StackRestore> entry : this.pendingStacks.entrySet()) {
                StackRestore restore = entry.getValue();
                if (mc.player == restore.player()
                        && mc.player.getInventory().getItem(entry.getKey()) == restore.predicted()) {
                    mc.player.getInventory().setItem(entry.getKey(), restore.original());
                }
            }
        }
        this.pendingStacks.clear();
    }

    public void tick() {
        if (this.ghostBlocks.isEmpty() || mc == null || !this.isGhostSession(mc.level)) {
            this.releaseWorldSync(true);
        }
        this.restorePendingStacks();
    }

    public void recordGhostBlockChange(ClientLevel level, BlockPos pos, BlockState state) {
        if (this.changingBlocks != null && level == this.ghostLevel) {
            this.changingBlocks.putIfAbsent(pos.immutable(), level.getBlockState(pos));
        } else if (this.isGhostSession(level)) {
            GhostBlock ghost = this.ghostBlocks.get(pos);
            if (ghost != null && state != ghost.predicted()) this.ghostBlocks.remove(pos);
        }
    }

    /** True while the local placement wrapper is applying its predicted block. */
    public synchronized boolean isPredictingPlacement(ClientLevel level) {
        return this.changingBlocks != null && this.ghostLevel == level
                && "placement".equals(this.changingOperation);
    }

    public boolean updateGhostServerState(ClientLevel level, BlockPos pos, BlockState state) {
        if (!this.isGhostSession(level)) return false;
        GhostBlock ghost = this.ghostBlocks.get(pos);
        if (ghost == null) return false;
        if (state == ghost.predicted()) {
            this.ghostBlocks.remove(pos);
            logger.info("GrimDisabler block prediction accepted by server: pos={}", pos);
            return false;
        }
        this.ghostBlocks.put(pos.immutable(), new GhostBlock(state, ghost.predicted()));
        logger.info("GrimDisabler deferred server block update: pos={}, server={}, predicted={}",
                pos, state, ghost.predicted());
        return true;
    }

    public boolean holdGhostPrediction(ClientLevel level, BlockPos pos) {
        if (!this.isGhostSession(level) || !this.ghostBlocks.containsKey(pos)) return false;
        logger.info("GrimDisabler deferred prediction rollback: pos={}", pos);
        return true;
    }

    public synchronized boolean captureWorldSyncPing(ClientboundPingPacket ping) {
        if (mc == null || mc.level == null || !this.isGhostSession(mc.level) || this.ghostBlocks.isEmpty()) {
            this.releaseWorldSync(true);
            return false;
        }
        int id = ping.getId();
        // KeepAlive and other Ping formats stay on their vanilla paths.
        if (id > 0 || id < -Short.MAX_VALUE) return false;
        if (this.heldWorldPongs.isEmpty()) {
            this.worldSyncHoldStartedNanos = System.nanoTime();
            logger.info("GrimDisabler world prediction sync held: first ping={}, blocks={}", id, this.ghostBlocks.size());
        }
        this.heldWorldPongs.addLast(new ServerboundPongPacket(id));
        return true;
    }

    public synchronized void releaseWorldSync(boolean send) {
        if (this.heldWorldPongs.isEmpty()) return;
        ArrayDeque<ServerboundPongPacket> releasing = new ArrayDeque<>(this.heldWorldPongs);
        this.heldWorldPongs.clear();
        long elapsedMs = (System.nanoTime() - this.worldSyncHoldStartedNanos) / 1_000_000L;
        this.worldSyncHoldStartedNanos = 0L;
        boolean connected = send && mc != null && mc.getConnection() != null
                && mc.getConnection() == this.connection && mc.level == this.ghostLevel;
        if (connected) {
            // All earlier responses must precede the next live one.
            for (ServerboundPongPacket pong : releasing) PacketUtil.sendQueued(pong);
        }
        logger.info("GrimDisabler world prediction sync {}: responses={}, duration={}ms",
                connected ? "released" : "discarded", releasing.size(), elapsedMs);
    }

    public void forgetGhostChunk(ClientLevel level, ChunkPos chunk) {
        if (level == this.ghostLevel) {
            this.ghostBlocks.keySet().removeIf(pos -> (pos.getX() >> 4) == chunk.x && (pos.getZ() >> 4) == chunk.z);
        }
    }

    public void onPositionApplied() {
        if (mc == null || mc.player == null || mc.level == null || !this.isGhostSession(mc.level)) return;
        AABB playerBounds = mc.player.getBoundingBox();
        CollisionContext context = CollisionContext.of(mc.player);
        for (Map.Entry<BlockPos, GhostBlock> entry : this.ghostBlocks.entrySet()) {
            BlockPos pos = entry.getKey();
            for (AABB box : entry.getValue().predicted().getCollisionShape(mc.level, pos, context).toAabbs()) {
                if (box.move(pos).intersects(playerBounds)) {
                    logger.info("GrimDisabler server correction intersects retained block: pos={}, player={}",
                            pos, mc.player.position());
                    break;
                }
            }
        }
    }

    private void restoreGhostBlocks() {
        // A disable inside an interaction callback is cleaned by its finally block.
        if (this.changingBlocks != null) return;
        this.restorePendingStacks();
        Map<BlockPos, GhostBlock> restoring = new LinkedHashMap<>(this.ghostBlocks);
        ClientLevel level = this.ghostLevel;
        ClientPacketListener ownerConnection = this.connection;
        this.ghostBlocks.clear();
        this.ghostLevel = null;
        this.connection = null;
        if (mc != null && mc.level != null && mc.level == level && mc.getConnection() == ownerConnection) {
            for (Map.Entry<BlockPos, GhostBlock> entry : restoring.entrySet()) {
                if (mc.level.getBlockState(entry.getKey()) == entry.getValue().predicted()) {
                    mc.level.setServerVerifiedBlockState(entry.getKey(), entry.getValue().original(), 19);
                    mc.level.setBlock(entry.getKey(), entry.getValue().original(), 19);
                }
            }
        }
    }

    public synchronized void finish(boolean release) {
        this.releaseWorldSync(release);
        if (release) this.restoreGhostBlocks();
        else {
            this.ghostBlocks.clear();
            this.pendingStacks.clear();
            this.changingBlocks = null;
            this.changingOperation = null;
            this.ghostLevel = null;
            this.connection = null;
        }
    }
}
