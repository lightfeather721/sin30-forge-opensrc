package client.sin30.modules.impl.movement;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.PacketEvent;
import client.sin30.event.impl.SlowdownEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.utils.misc.PacketUtil;

/** AttackReduce NoSlow state machine without the former BMWClient implementation. */
public final class NoSlow extends Module {
    public static NoSlow INSTANCE;
    public static boolean releaseItemSent;

    private AttackReduceState state = AttackReduceState.IDLE;
    private boolean packetGuard;
    private boolean physicallySwapped;
    private boolean interactionThisTick;
    private boolean noSlowActive;
    private final Queue<Packet<ClientGamePacketListener>> inboundPackets =
            new ConcurrentLinkedQueue<>();

    public NoSlow() {
        super("NoSlow", Category.MOVEMENT);
        INSTANCE = this;
    }

    @Override
    protected void onEnable() {
        this.clearState();
    }

    @Override
    protected void onDisable() {
        this.reset(true);
        releaseItemSent = false;
    }

    @EventTarget
    public void onSlowdown(SlowdownEvent event) {
        if (mc.player == null || !mc.player.isUsingItem()) return;
        if (this.state == AttackReduceState.USING && this.noSlowActive
                && !this.interactionThisTick && !this.isSoup(mc.player.getUseItem())) {
            event.setSlowDown(false);
        }
    }

    @EventTarget
    public void onTick(TickEvent event) {
        if (mc.player == null || mc.getConnection() == null) return;
        this.interactionThisTick = false;
        if (this.state == AttackReduceState.PREPARED) {
            this.reset(false);
            return;
        }
        if (this.state == AttackReduceState.FLUSH) {
            this.flushInbound();
            this.clearState();
            return;
        }
        if (this.state == AttackReduceState.USING && !mc.player.isUsingItem()) {
            this.noSlowActive = false;
            if (this.physicallySwapped) mc.options.keyUse.setDown(false);
            this.state = this.physicallySwapped
                    ? AttackReduceState.RESTORE_ON_MOVE : AttackReduceState.WAIT_FLUSH;
        }
    }

    @EventTarget
    @SuppressWarnings("unchecked")
    public void onPacket(PacketEvent event) {
        if (mc.player == null) return;
        Packet<?> packet = event.getPacket();
        if (event.isIncoming() || event.isCancelled()) return;
        if (this.packetGuard) return;
        if (packet instanceof ServerboundMovePlayerPacket) {
            this.advanceOnMove();
            return;
        }
        if (packet instanceof ServerboundPlayerActionPacket action
                && action.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM
                && this.state == AttackReduceState.USING) {
            releaseItemSent = true;
            this.noSlowActive = false;
            this.state = AttackReduceState.RELEASED;
            return;
        }
        if (packet instanceof ServerboundUseItemOnPacket) {
            this.interactionThisTick = true;
            if (this.state == AttackReduceState.PREPARED) this.reset(false);
            return;
        }
        if (!(packet instanceof ServerboundUseItemPacket use)) return;

        ItemStack stack = mc.player.getItemInHand(use.getHand());
        if (this.isChargedCrossbow(stack) || this.isSoup(stack)
                || !this.isUseAction(stack.getUseAnimation()) || this.bothHandsConsumable()) {
            if (this.state == AttackReduceState.PREPARED) this.reset(false);
            return;
        }
        if (mc.crosshairPickEntity != null || stack.getUseAnimation() == UseAnim.BOW
                || stack.getUseAnimation() == UseAnim.CROSSBOW
                || stack.getUseAnimation() == UseAnim.SPEAR) {
            this.beginUse(false);
            return;
        }

        event.setCancelled(true);
        this.beginUse(true);
        this.sendSwap();
        this.physicallySwapped = true;
        InteractionHand opposite = use.getHand() == InteractionHand.MAIN_HAND
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        boolean outerGuard = this.packetGuard;
        this.packetGuard = true;
        try {
            PacketUtil.sendQueued(new ServerboundUseItemPacket(opposite, use.getSequence()));
        } finally {
            this.packetGuard = outerGuard;
        }
    }

    @EventTarget(value = 1)
    @SuppressWarnings("unchecked")
    public void onReceive(client.sin30.event.impl.ReceivePacketEvent event) {
        if (event.isCancelled() || mc.player == null) return;
        if (this.state != AttackReduceState.IDLE && this.state != AttackReduceState.PREPARED && !this.isPassthrough(event.getPacket())) {
            event.setCancelled(true); this.inboundPackets.add(event.getPacket());
        }
    }
    @EventTarget public void onWorldChange(client.sin30.event.impl.WorldChangeEvent event) { clearState(); releaseItemSent = false; }
    @EventTarget public void onDisconnect(client.sin30.event.impl.DisconnectEvent event) { clearState(); releaseItemSent = false; }

    private void sendSwap() {
        if (mc.player == null || mc.getConnection() == null) return;
        boolean outerGuard = this.packetGuard;
        this.packetGuard = true;
        try {
            PacketUtil.sendQueued(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,
                    BlockPos.ZERO, Direction.DOWN));
        } finally {
            this.packetGuard = outerGuard;
        }
    }

    private void beginUse(boolean releasePhysicalUseKey) {
        this.noSlowActive = true;
        this.physicallySwapped = releasePhysicalUseKey;
        this.state = AttackReduceState.USING;
        this.inboundPackets.clear();
    }

    private void advanceOnMove() {
        if (this.state == AttackReduceState.RELEASED) {
            this.state = this.physicallySwapped
                    ? AttackReduceState.RESTORE_ON_MOVE : AttackReduceState.FLUSH;
            return;
        }
        if (this.state == AttackReduceState.RESTORE_ON_MOVE) {
            if (this.physicallySwapped) this.sendSwap();
            this.physicallySwapped = false;
            this.state = AttackReduceState.FLUSH;
        } else if (this.state == AttackReduceState.WAIT_FLUSH) {
            this.state = AttackReduceState.FLUSH;
        }
    }

    private void reset(boolean restoreSwap) {
        if (restoreSwap && this.physicallySwapped
                && mc.player != null && mc.getConnection() != null) this.sendSwap();
        this.flushInbound();
        this.clearState();
    }

    private void clearState() {
        this.state = AttackReduceState.IDLE;
        this.packetGuard = false;
        this.physicallySwapped = false;
        this.interactionThisTick = false;
        this.noSlowActive = false;
        this.inboundPackets.clear();
    }

    private void flushInbound() {
        if (mc.getConnection() == null) {
            this.inboundPackets.clear();
            return;
        }
        while (!this.inboundPackets.isEmpty()) {
            Packet<ClientGamePacketListener> packet = this.inboundPackets.poll();
            if (packet == null) continue;
            try {
                packet.handle(mc.getConnection());
            } catch (Exception ignored) {
            }
        }
    }

    private boolean isChargedCrossbow(ItemStack stack) {
        return stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack);
    }

    private boolean isSoup(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        String name = stack.getItem().getClass().getSimpleName();
        return name.contains("BowlFood") || name.contains("SuspiciousStew");
    }

    private boolean bothHandsConsumable() {
        return this.isConsumeAction(mc.player.getMainHandItem().getUseAnimation())
                && this.isConsumeAction(mc.player.getOffhandItem().getUseAnimation());
    }

    private boolean isConsumeAction(UseAnim action) {
        return action == UseAnim.EAT || action == UseAnim.DRINK;
    }

    private boolean isUseAction(UseAnim action) {
        return action == UseAnim.EAT || action == UseAnim.DRINK
                || action == UseAnim.SPEAR || action == UseAnim.BOW
                || action == UseAnim.CROSSBOW;
    }

    private boolean isPassthrough(Packet<?> packet) {
        if (packet instanceof ClientboundSetEntityMotionPacket motion) {
            return mc.player == null || motion.getId() != mc.player.getId();
        }
        if (packet instanceof ClientboundSetEntityDataPacket data) {
            return mc.player == null || data.id() != mc.player.getId();
        }
        return packet instanceof ClientboundSetDisplayObjectivePacket
                || packet instanceof ClientboundSetEquipmentPacket
                || packet instanceof ClientboundAddEntityPacket
                || packet instanceof ClientboundRemoveEntitiesPacket
                || packet instanceof ClientboundSetHealthPacket
                || packet instanceof ClientboundContainerSetContentPacket
                || packet instanceof ClientboundEntityEventPacket
                || packet instanceof ClientboundSetObjectivePacket
                || packet instanceof ClientboundSetScorePacket
                || packet instanceof ClientboundSetSubtitleTextPacket
                || packet instanceof ClientboundSetTitleTextPacket
                || packet instanceof ClientboundMoveEntityPacket
                || packet instanceof ClientboundTeleportEntityPacket
                || packet instanceof ClientboundRotateHeadPacket
                || packet instanceof ClientboundDamageEventPacket
                || packet instanceof ClientboundSoundPacket
                || packet instanceof ClientboundSoundEntityPacket
                || packet instanceof ClientboundLevelEventPacket
                || packet instanceof ClientboundLevelParticlesPacket
                || packet instanceof ClientboundLightUpdatePacket
                || packet instanceof ClientboundSetTimePacket
                || packet instanceof ClientboundSystemChatPacket
                || packet instanceof ClientboundBundlePacket
                || packet instanceof ClientboundPlayerChatPacket;
    }

    public static boolean isBlocking(Minecraft minecraft) {
        return false;
    }

    public static boolean shouldBypassBlockInteraction(Minecraft minecraft) {
        if (INSTANCE == null || !INSTANCE.isEnabled() || minecraft.player == null
                || minecraft.hitResult == null
                || minecraft.hitResult.getType() != HitResult.Type.BLOCK
                || isCurrentInteractiveBlock(minecraft)) return false;
        ItemStack main = minecraft.player.getMainHandItem();
        ItemStack off = minecraft.player.getOffhandItem();
        if (main.getItem() instanceof BlockItem) return false;
        return INSTANCE.isUseAction(main.getUseAnimation()) && !INSTANCE.isSoup(main)
                || INSTANCE.isUseAction(off.getUseAnimation()) && !INSTANCE.isSoup(off);
    }

    private static boolean isCurrentInteractiveBlock(Minecraft minecraft) {
        if (!(minecraft.hitResult instanceof BlockHitResult hit) || minecraft.level == null) return false;
        BlockState state = minecraft.level.getBlockState(hit.getBlockPos());
        if (state == null || state.isAir()) return false;
        if (state.getMenuProvider(minecraft.level, hit.getBlockPos()) != null) return true;
        Object block = state.getBlock();
        return block instanceof AbstractCauldronBlock || block instanceof BedBlock
                || block instanceof BellBlock || block instanceof ButtonBlock
                || block instanceof CakeBlock || block instanceof CandleCakeBlock
                || block instanceof ComposterBlock || block instanceof DoorBlock
                || block instanceof FenceGateBlock || block instanceof JukeboxBlock
                || block instanceof LecternBlock || block instanceof LeverBlock
                || block instanceof NoteBlock || block instanceof RespawnAnchorBlock
                || block instanceof TrapDoorBlock;
    }

    public static boolean shouldCancelAttackReduceStartUse(Minecraft minecraft) {
        if (INSTANCE == null || !INSTANCE.isEnabled() || minecraft.player == null) return false;
        if (INSTANCE.state != AttackReduceState.IDLE && INSTANCE.state != AttackReduceState.PREPARED) return true;
        ItemStack main = minecraft.player.getMainHandItem();
        ItemStack off = minecraft.player.getOffhandItem();
        boolean supported = INSTANCE.isUseAction(main.getUseAnimation()) && !INSTANCE.isSoup(main)
                || INSTANCE.isUseAction(off.getUseAnimation()) && !INSTANCE.isSoup(off);
        if (supported) INSTANCE.state = AttackReduceState.PREPARED;
        return false;
    }

    public static boolean isProcessing() {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.mc.player != null
                && INSTANCE.mc.player.isUsingItem();
    }

    public static boolean isAttackReduceSessionActive() {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.state != AttackReduceState.IDLE;
    }

    private enum AttackReduceState {
        IDLE, PREPARED, USING, RELEASED, RESTORE_ON_MOVE, WAIT_FLUSH, FLUSH
    }
}
