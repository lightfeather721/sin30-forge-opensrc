package client.sin30.modules.impl.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.RedStoneOreBlock;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import client.sin30.event.impl.MotionEvent;
import client.sin30.event.impl.UpdateHeldItemEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.utils.game.ItemUtil;
import client.sin30.event.EventTarget;

public class AutoTools
extends Module {
    public static AutoTools INSTANCE;
    private final BooleanSetting checkSword = new BooleanSetting("Check Sword", true);
    private final BooleanSetting switchBack = new BooleanSetting("Switch Back", true);
    private final BooleanSetting silent = new BooleanSetting("Silent", true);
    private int previousSlot = -1;
    private BlockPos requestedTarget;
    private int requestedTargetTicks;

    public AutoTools() {
        super("AutoTools", Category.WORLD);
        INSTANCE = this;
    }

    @Override protected void onDisable() { restoreSlot(); }

    @EventTarget public void onWorldChange(client.sin30.event.impl.WorldChangeEvent event) { clearState(); }
    @EventTarget public void onDisconnect(client.sin30.event.impl.DisconnectEvent event) { clearState(); }

    private void clearState() {
        previousSlot = -1; requestedTarget = null; requestedTargetTicks = 0;
    }
    private void restoreSlot() {
        if (switchBack.getValue() && previousSlot >= 0 && mc.player != null) select(previousSlot);
        clearState();
    }
    private void select(int slot) {
        mc.player.getInventory().selected = slot;
        // Normal mining selects locally after movement, as in the original AutoTools.
        // Vanilla tick/continueDestroyBlock synchronizes the slot before the next action.
    }

    @EventTarget
    public void onUpdateHeldItem(UpdateHeldItemEvent updateHeldItemEvent) {
        if (mc.player == null) {
            return;
        }
        if (this.switchBack.getValue() && this.silent.getValue() && updateHeldItemEvent.getHand() == InteractionHand.MAIN_HAND && this.previousSlot != -1) {
            updateHeldItemEvent.setItemStack(mc.player.getInventory().getItem(this.previousSlot));
        }
    }

    @EventTarget
    public void onMotion(MotionEvent motionEvent) {
        if (mc.player == null || mc.gameMode == null) {
            return;
        }
        if (motionEvent.isPost()) {
            if (mc.gameMode.isDestroying()) {
                int bestSlot;
                ItemStack heldStack;
                boolean hasRequestedTarget = this.requestedTarget != null && this.requestedTargetTicks > 0;
                if (!hasRequestedTarget && this.checkSword.getValue() && (heldStack = mc.player.getMainHandItem()).getItem() instanceof SwordItem) {
                    return;
                }
                BlockPos target = hasRequestedTarget ? this.requestedTarget : null;
                if (target == null && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK) {
                    target = ((BlockHitResult)mc.hitResult).getBlockPos();
                }
                if (target != null && (bestSlot = this.getBestToolSlot(target)) != -1 && bestSlot != mc.player.getInventory().selected) {
                    if (this.previousSlot == -1) {
                        this.previousSlot = mc.player.getInventory().selected;
                    }
                    select(bestSlot);
                }
                if (this.requestedTargetTicks > 0) {
                    this.requestedTargetTicks--;
                    if (this.requestedTargetTicks == 0) {
                        this.requestedTarget = null;
                    }
                }
            }
        } else if (!mc.gameMode.isDestroying() && this.previousSlot != -1) {
            restoreSlot();
        }
    }

    public int getBestToolSlot(BlockPos blockPos) {
        if (mc.player == null || mc.level == null) {
            return -1;
        }
        BlockState blockState = mc.level.getBlockState(blockPos);
        Block block = blockState.getBlock();
        int bestSlot = 0;
        float bestSpeed = 1.0f;
        for (int i = 0; i < 9; ++i) {
            int efficiencyLevel;
            ItemStack itemStack = mc.player.getInventory().getItem(i);
            if (ItemUtil.isWeaponItem(itemStack) || itemStack.isEmpty() || blockState.isAir() || itemStack.getItem() instanceof SwordItem && !(block instanceof WebBlock)) continue;
            float destroySpeed = itemStack.getItem().getDestroySpeed(itemStack, blockState);
            if (destroySpeed > 1.0f && !(block instanceof DropExperienceBlock) && !(block instanceof RedStoneOreBlock) && (efficiencyLevel = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_EFFICIENCY, itemStack)) > 0) {
                destroySpeed += (float)(efficiencyLevel * efficiencyLevel + 1);
            }
            if (!(destroySpeed > bestSpeed)) continue;
            bestSlot = i;
            bestSpeed = destroySpeed;
        }
        if (bestSpeed > 1.0f) {
            return bestSlot;
        }
        return -1;
    }

    
    public void equipBestTool(BlockPos blockPos) {
        if (blockPos == null || mc.player == null || mc.level == null) {
            return;
        }
        this.requestedTarget = blockPos.immutable();
        this.requestedTargetTicks = 3;
        int bestSlot = this.getBestToolSlot(blockPos);
        if (bestSlot != -1 && bestSlot != mc.player.getInventory().selected) {
            if (this.previousSlot == -1) {
                this.previousSlot = mc.player.getInventory().selected;
            }
            select(bestSlot);
        }
        // An explicit caller (Nuker) starts mining immediately. startDestroyBlock does
        // not sync the slot, so flush here even when a normal selection is still pending.
        if (bestSlot != -1 && mc.gameMode != null) client.sin30.utils.game.PlayerUtil.sendCarriedItem();
    }
}
