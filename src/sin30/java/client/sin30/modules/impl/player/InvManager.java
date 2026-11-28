package client.sin30.modules.impl.player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemNameBlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.block.SlabBlock;
import org.apache.commons.lang3.tuple.Pair;
import client.sin30.event.impl.MotionEvent;
import client.sin30.event.impl.PacketEvent;
import client.sin30.event.impl.SprintEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.modules.impl.movement.GuiMove;
import client.sin30.modules.impl.movement.Scaffold;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.ActionSetting;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.utils.animation.Timer;
import client.sin30.utils.game.BlockUtil;
import client.sin30.utils.game.ItemUtil;
import client.sin30.utils.game.MovementUtil;
import client.sin30.utils.misc.ChatUtil;
import client.sin30.utils.misc.PacketUtil;
import client.sin30.event.EventTarget;
import client.sin30.gui.click.InvManagerSlotScreen;

public class InvManager extends Module {
    public static InvManager INSTANCE;

    private final NumberSetting actionDelaySetting = new NumberSetting("Delay", 200, 0, 500, 10);
    private final NumberSetting sprintDelayTicksSetting = new NumberSetting("Open Delay", 2, 0, 10, 1);
    private final NumberSetting dropDelaySetting = new NumberSetting("Drop Delay", 200, 0, 500, 10);
    private final BooleanSetting autoArmorSetting = new BooleanSetting("Auto Armor", true);
    private final BooleanSetting throwItemsSetting = new BooleanSetting("Throw Items", true);
    private final ModeSetting offhandItemSetting = new ModeSetting("Offhand Items", "Golden Apple", "Projectile", "Fishing Rod", "Block", "None")
            .withDefault("Projectile");
    private final ModeSetting bowPrioritySetting = new ModeSetting("Bow Priority", "Crossbow", "Punch Bow")
            .withDefault("Crossbow");
    private final BooleanSetting inventoryOnlySetting = new BooleanSetting("Inventory Only", true);
    private final BooleanSetting fastThrowSetting = new BooleanSetting("Fast Throw", false);
    public final ActionSetting editSlot = new ActionSetting("Edit Slot", this::openSlotEditor);
    private final NumberSetting maxEggsSnowballsSetting = new NumberSetting("Max Eggs & Snowballs Size", 64, 16, 256, 16);
    public final NumberSetting maxBlockSizeSetting = new NumberSetting("Max Block Size", 256, 64, 512, 64);
    private final NumberSetting maxFoodSizeSetting = new NumberSetting("Max Food Size", 128, 32, 256, 32);
    private final NumberSetting maxRodSizeSetting = new NumberSetting("Max Rod Size", 1, 1, 16, 1);
    private final NumberSetting swordSlotSetting = new NumberSetting("Sword Slot", 0, 0, 9, 1);
    private final NumberSetting blockSlotSetting = new NumberSetting("Block Slot", 0, 0, 9, 1);
    private final NumberSetting axeSlotSetting = new NumberSetting("Axe Slot", 0, 0, 9, 1);
    private final NumberSetting pickaxeSlotSetting = new NumberSetting("Pickaxe Slot", 0, 0, 9, 1);
    private final NumberSetting bowSlotSetting = new NumberSetting("Bow Slot", 0, 0, 9, 1);
    private final NumberSetting waterBucketSlotSetting = new NumberSetting("Water Bucket Slot", 0, 0, 9, 1);
    private final NumberSetting pearlSlotSetting = new NumberSetting("Ender Pearl Slot", 0, 0, 9, 1);
    private final NumberSetting goldenAppleSlotSetting = new NumberSetting("Golden Apple Slot", 0, 0, 9, 1);
    private final NumberSetting eggsSnowballsSlotSetting = new NumberSetting("Eggs & Snowballs Slot", 0, 0, 9, 1);
    private final NumberSetting slimeBallSlotSetting = new NumberSetting("Slime Ball Slot", 0, 0, 9, 1);
    private final NumberSetting crystalSlotSetting = new NumberSetting("Crystal Slot", 0, 0, 9, 1);
    private final NumberSetting cobwebSlotSetting = new NumberSetting("Cobweb Slot", 0, 0, 9, 1);

    private static final Timer actionTimer = new Timer();

    private boolean didInventoryAction = false;
    private boolean pendingOffhandPlace = false;
    private int idleTicks = 0;
    private int sprintWaitTicks = 0;
    public static boolean isPerformingAction = false;
    private boolean wasSprinting = false;
    private boolean skipNextTick = false;
    private boolean justClosedInventory = false;
    private final Queue<Packet<ServerGamePacketListener>> pendingPackets = new ConcurrentLinkedQueue<>();
    private int sprintDelayTicks = 0;
    private boolean managedInventoryClick;
    private int operationCooldownTicks;
    private boolean sortingSprintSuppressed;
    private boolean resumeSprintAfterSorting;
    private boolean resumeSprintKeyAfterSorting;
    private long lastManagedClickAt;
    private PendingInventoryClick pendingManagedClick;
    private int postSortWalkTicks;
    private boolean pendingSprintResume;
    private boolean pendingSprintResumeKey;
    private int sprintResumeTick;
    private boolean walkTransitionArmed;
    private int walkReadyTick;
    private int sortingIdleTicks;
    private boolean sortingActionSeen;

    public InvManager() {
        super("InvManager", Category.PLAYER, 66);
        INSTANCE = this;
        this.swordSlotSetting.setVisibility(() -> false);
        this.blockSlotSetting.setVisibility(() -> false);
        this.axeSlotSetting.setVisibility(() -> false);
        this.pickaxeSlotSetting.setVisibility(() -> false);
        this.bowSlotSetting.setVisibility(() -> false);
        this.waterBucketSlotSetting.setVisibility(() -> false);
        this.pearlSlotSetting.setVisibility(() -> false);
        this.goldenAppleSlotSetting.setVisibility(() -> false);
        this.eggsSnowballsSlotSetting.setVisibility(() -> false);
        this.slimeBallSlotSetting.setVisibility(() -> false);
        this.crystalSlotSetting.setVisibility(() -> false);
        this.cobwebSlotSetting.setVisibility(() -> false);
    }

    private void openSlotEditor() {
        if (mc != null) mc.setScreen(new InvManagerSlotScreen(mc.screen, this));
    }

    public static String[] slotRoles() {
        return new String[]{"None", "Sword", "Blocks", "Axe", "Pickaxe", "Bow",
                "Water Bucket", "Ender Pearl", "Golden Apple", "Eggs & Snowballs",
                "Slime Ball", "Crystal", "Cobweb"};
    }

    public String getSlotRole(int hotbarSlot) {
        if (hotbarSlot < 0 || hotbarSlot >= 9) return "None";
        int value = hotbarSlot + 1;
        if (this.swordSlot() == value) return "Sword";
        if (this.blockSlot() == value) return "Blocks";
        if (this.axeSlot() == value) return "Axe";
        if (this.pickaxeSlot() == value) return "Pickaxe";
        if (this.bowSlot() == value) return "Bow";
        if (this.waterBucketSlot() == value) return "Water Bucket";
        if (this.pearlSlot() == value) return "Ender Pearl";
        if (this.goldenAppleSlot() == value) return "Golden Apple";
        if (this.projectileSlot() == value) return "Eggs & Snowballs";
        if (this.slimeBallSlotSetting.getValue().intValue() == value) return "Slime Ball";
        if (this.crystalSlotSetting.getValue().intValue() == value) return "Crystal";
        if (this.cobwebSlotSetting.getValue().intValue() == value) return "Cobweb";
        return "None";
    }

    public void setSlotRole(int hotbarSlot, String role) {
        if (hotbarSlot < 0 || hotbarSlot >= 9) return;
        int slot = hotbarSlot + 1;
        NumberSetting selected = this.slotSetting(role);
        for (NumberSetting setting : this.slotSettings()) {
            if (setting == selected || setting.getValue().intValue() == slot) setting.setValue(0);
        }
        if (selected != null) selected.setValue(slot);
    }

    public void resetSlotRoles() {
        for (NumberSetting setting : this.slotSettings()) setting.setValue(0);
    }

    private NumberSetting slotSetting(String role) {
        return switch (role == null ? "None" : role) {
            case "Sword" -> this.swordSlotSetting;
            case "Blocks" -> this.blockSlotSetting;
            case "Axe" -> this.axeSlotSetting;
            case "Pickaxe" -> this.pickaxeSlotSetting;
            case "Bow" -> this.bowSlotSetting;
            case "Water Bucket" -> this.waterBucketSlotSetting;
            case "Ender Pearl" -> this.pearlSlotSetting;
            case "Golden Apple" -> this.goldenAppleSlotSetting;
            case "Eggs & Snowballs" -> this.eggsSnowballsSlotSetting;
            case "Slime Ball" -> this.slimeBallSlotSetting;
            case "Crystal" -> this.crystalSlotSetting;
            case "Cobweb" -> this.cobwebSlotSetting;
            default -> null;
        };
    }

    private List<NumberSetting> slotSettings() {
        return List.of(this.swordSlotSetting, this.blockSlotSetting, this.axeSlotSetting,
                this.pickaxeSlotSetting, this.bowSlotSetting, this.waterBucketSlotSetting,
                this.pearlSlotSetting, this.goldenAppleSlotSetting, this.eggsSnowballsSlotSetting,
                this.slimeBallSlotSetting, this.crystalSlotSetting, this.cobwebSlotSetting);
    }

    @EventTarget public void onWorldChange(client.sin30.event.impl.WorldChangeEvent event) { onDisable(); }
    @EventTarget public void onDisconnect(client.sin30.event.impl.DisconnectEvent event) { onDisable(); }

    private boolean autoArmorEnabled() { return this.autoArmorSetting.getValue(); }
    private boolean throwItemsEnabled() { return this.throwItemsSetting.getValue(); }
    private int swordSlot() { return this.swordSlotSetting.getValue().intValue(); }
    private int blockSlot() { return this.blockSlotSetting.getValue().intValue(); }
    private int axeSlot() { return this.axeSlotSetting.getValue().intValue(); }
    private int pickaxeSlot() { return this.pickaxeSlotSetting.getValue().intValue(); }
    private int bowSlot() { return this.bowSlotSetting.getValue().intValue(); }
    private int waterBucketSlot() { return this.waterBucketSlotSetting.getValue().intValue(); }
    private int pearlSlot() { return this.pearlSlotSetting.getValue().intValue(); }
    private int goldenAppleSlot() { return this.goldenAppleSlotSetting.getValue().intValue(); }
    private int projectileSlot() { return this.eggsSnowballsSlotSetting.getValue().intValue(); }
    private int maxBlocks() { return this.maxBlockSizeSetting.getValue().intValue(); }
    private int maxProjectiles() { return this.maxEggsSnowballsSetting.getValue().intValue(); }
    private int maxArrowsValue() { return 256; }
    private int maxWaterBucketsValue() { return 1; }
    private int maxLavaBucketsValue() { return 1; }
    private int throwDelay() { return this.dropDelaySetting.getValue().intValue(); }

    @Override
    protected void onDisable() {
        this.pendingPackets.clear();
        this.pendingManagedClick = null;
        this.pendingOffhandPlace = false;
        this.didInventoryAction = false;
        this.finishSortingSprintSuppression();
        if (this.pendingSprintResume && mc.player != null) {
            mc.options.keySprint.setDown(this.pendingSprintResumeKey);
        }
        this.pendingSprintResume = false;
        this.pendingSprintResumeKey = false;
        this.sprintResumeTick = 0;
        this.walkTransitionArmed = false;
        this.sprintDelayTicks = 0;
        isPerformingAction = false;
        this.skipNextTick = false;
        this.justClosedInventory = false;
        this.wasSprinting = false;
        this.managedInventoryClick = false;
        this.operationCooldownTicks = 0;
        this.lastManagedClickAt = 0L;
        super.onDisable();
    }

    
    public static boolean isInventoryWalkTransitionActive() {
        return INSTANCE != null && INSTANCE.sortingSprintSuppressed;
    }

    /** Compatibility hooks used by the imported Disabler module. */
    public void suppressSprintForInventory() {
        if (mc == null || mc.player == null) return;
        mc.options.keySprint.setDown(false);
        mc.player.setSprinting(false);
    }

    public boolean isInventoryOnly() {
        return this.inventoryOnlySetting.getValue();
    }

    public boolean hasPendingActions() {
        return isPerformingAction || !this.pendingPackets.isEmpty()
                || this.pendingManagedClick != null || this.pendingOffhandPlace;
    }

    @EventTarget
    public void onSprint(SprintEvent event) {
        if (mc.player == null) return;
        if (this.sortingSprintSuppressed) {
            
            
            
            
            
            
            this.walkTransitionArmed = false;
            mc.options.keySprint.setDown(false);
            mc.player.setSprinting(false);
            return;
        }
        if (this.pendingSprintResume) {
            if (mc.player.tickCount < this.sprintResumeTick) {
                mc.options.keySprint.setDown(false);
                mc.player.setSprinting(false);
                return;
            }
            boolean restoreKey = this.pendingSprintResumeKey;
            this.pendingSprintResume = false;
            this.pendingSprintResumeKey = false;
            this.sprintResumeTick = 0;
            mc.options.keySprint.setDown(restoreKey);
            if (mc.player.input != null
                    && mc.player.input.forwardImpulse > 0.0f
                    && !mc.player.isShiftKeyDown()) {
                
                
                
                mc.player.setSprinting(true);
            }
        }
    }

    @EventTarget public void onReceive(client.sin30.event.impl.ReceivePacketEvent event) {
        if (!event.isCancelled() && event.getPacket() instanceof ClientboundOpenScreenPacket) { operationCooldownTicks = Math.max(operationCooldownTicks, 5); isPerformingAction = false; }
    }

    @EventTarget
    public void onPacket(PacketEvent event) {
        Packet<?> packet = event.getPacket();
        if (mc.player == null || mc.getConnection() == null) {
            return;
        }

        if (event.isIncoming() || event.isCancelled()) return;

        if (this.managedInventoryClick && packet instanceof ServerboundContainerClickPacket) {
            return;
        }

        
        
        if (this.isPlayerOperationPacket(packet)) {
            this.operationCooldownTicks = Math.max(this.operationCooldownTicks, 4);
            isPerformingAction = false;
            this.finishSortingSprintSuppression();
        }
        if (packet instanceof ServerboundContainerClosePacket) {
            this.didInventoryAction = false;
            this.sprintWaitTicks = 0;
        }

        
        
        if (packet instanceof ServerboundPlayerCommandPacket command) {
            if (command.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING) {
                if (this.sortingSprintSuppressed) {
                    this.resumeSprintAfterSorting = true;
                    if (!this.walkTransitionArmed) {
                        this.wasSprinting = false;
                        mc.options.keySprint.setDown(false);
                        mc.player.setSprinting(false);
                        event.setCancelled(true);
                        return;
                    }
                }
                this.wasSprinting = true;
            } else if (command.getAction() == ServerboundPlayerCommandPacket.Action.STOP_SPRINTING) {
                this.wasSprinting = false;
            }
        }

        if (!GuiMove.INSTANCE.isEnabled()) {
            
            
            
            
            return;
        }

        if (isPerformingAction && packet instanceof ServerboundPlayerInputPacket input) {
            if (mc.player.isSprinting()) {
                mc.player.setSprinting(false);
                event.setCancelled(true);
                PacketUtil.sendQueued(new ServerboundPlayerInputPacket(
                        input.getXxa(), input.getZza(), input.isJumping(), input.isShiftKeyDown()));
                return;
            }
        }

        
        
        
        
        
        
        
    }

    @EventTarget
    public void onMotion(MotionEvent event) {
        if (!event.isPost()
                || this.inventoryOnlySetting.getValue()
                || !GuiMove.INSTANCE.isEnabled()
                || mc.player == null) {
            return;
        }
        if (this.pendingPackets.isEmpty()) {
            this.sprintDelayTicks = 0;
            if (this.justClosedInventory) {
                this.justClosedInventory = false;
            }
            return;
        }
        if (this.wasSprinting || mc.player.isSprinting()) {
            this.skipNextTick = true;
            this.sprintDelayTicks = 2 + this.sprintDelayTicksSetting.getValue().intValue();
            return;
        }
        if (this.sprintDelayTicks > 0) {
            this.sprintDelayTicks--;
            return;
        }
        while (!this.pendingPackets.isEmpty()) {
            Packet<ServerGamePacketListener> packet = this.pendingPackets.poll();
            ChatUtil.print("Releasing Packet: " + packet.getClass().getName());
            PacketUtil.sendQueued(packet);
        }
        PacketUtil.sendQueued(new ServerboundContainerClosePacket(mc.player.inventoryMenu.containerId));
        this.justClosedInventory = true;
    }

    private boolean validateSlotConfig() {
        List<Pair<Boolean, NumberSetting>> entries = new ArrayList<>();
        entries.add(Pair.of(this.swordSlotSetting.getValue().intValue() != 0, this.swordSlotSetting));
        entries.add(Pair.of(this.axeSlotSetting.getValue().intValue() != 0, this.axeSlotSetting));
        entries.add(Pair.of(this.pickaxeSlotSetting.getValue().intValue() != 0, this.pickaxeSlotSetting));
        entries.add(Pair.of(this.bowSlotSetting.getValue().intValue() != 0, this.bowSlotSetting));
        entries.add(Pair.of(this.waterBucketSlotSetting.getValue().intValue() != 0, this.waterBucketSlotSetting));
        entries.add(Pair.of(this.pearlSlotSetting.getValue().intValue() != 0, this.pearlSlotSetting));
        entries.add(Pair.of(this.slimeBallSlotSetting.getValue().intValue() != 0, this.slimeBallSlotSetting));
        entries.add(Pair.of(this.crystalSlotSetting.getValue().intValue() != 0, this.crystalSlotSetting));
        entries.add(Pair.of(this.cobwebSlotSetting.getValue().intValue() != 0, this.cobwebSlotSetting));
        entries.add(Pair.of(this.eggsSnowballsSlotSetting.getValue().intValue() != 0, this.eggsSnowballsSlotSetting));
        if (!"Golden Apple".equals(this.offhandItemSetting.getValue())) {
            entries.add(Pair.of(this.goldenAppleSlotSetting.getValue().intValue() != 0, this.goldenAppleSlotSetting));
        }
        if (!"Block".equals(this.offhandItemSetting.getValue())) {
            entries.add(Pair.of(this.blockSlotSetting.getValue().intValue() != 0, this.blockSlotSetting));
        }
        HashSet<Integer> usedSlots = new HashSet<>();
        for (Pair<Boolean, NumberSetting> entry : entries) {
            if (!entry.getKey()) continue;
            int slot = entry.getValue().getValue().intValue() - 1;
            if (!usedSlots.add(slot)) return false;
        }
        return true;
    }

    @EventTarget
    public void onMotionManage(MotionEvent event) {
        if (!event.isPost() || mc.player == null || mc.getConnection() == null || mc.gameMode == null) {
            return;
        }
        this.updateSortingSprintSuppression();
        if (this.operationCooldownTicks > 0) {
            this.operationCooldownTicks--;
            isPerformingAction = false;
            return;
        }
        if (this.pendingManagedClick != null) {
            if (mc.screen != null && !(mc.screen instanceof InventoryScreen)) {
                this.pendingManagedClick = null;
                this.finishSortingSprintSuppression();
                isPerformingAction = false;
                return;
            }
            if (mc.player.tickCount < this.pendingManagedClick.scheduledTick()) {
                isPerformingAction = true;
                return;
            }
            PendingInventoryClick click = this.pendingManagedClick;
            this.pendingManagedClick = null;
            this.executeManagedInventoryClick(click.slot(), click.button(), click.clickType());
            this.lastManagedClickAt = System.currentTimeMillis();
            isPerformingAction = true;
            return;
        }
        if (!this.validateSlotConfig()) {
            isPerformingAction = false;
            this.finishSortingSprintSuppression();
            this.setEnabled(false);
            this.skipNextTick = true;
            return;
        }
        if (ItemUtil.hasServerItem()) {
            isPerformingAction = false;
            this.finishSortingSprintSuppression();
            this.skipNextTick = true;
            return;
        }

        if (MovementUtil.isInputActive()) {
            this.idleTicks = 0;
        } else {
            this.idleTicks++;
        }

        boolean externalContainerOpen = false;
        AbstractContainerMenu menu = mc.player.containerMenu;
        if (mc.screen instanceof ContainerScreen containerScreen) {
            String title = containerScreen.getTitle().getString();
            String chest = Component.translatable("container.chest").getString();
            String chestDouble = Component.translatable("container.chestDouble").getString();
            if (title.equals(chest) || title.equals(chestDouble) || title.equals("Chest")) {
                externalContainerOpen = true;
            }
        }
        if (menu instanceof FurnaceMenu || menu instanceof BrewingStandMenu) {
            externalContainerOpen = true;
        }

        
        
        
        boolean blockedByMode = this.inventoryOnlySetting.getValue()
                ? !(mc.screen instanceof InventoryScreen)
                : mc.screen != null && !(mc.screen instanceof InventoryScreen);

        if (externalContainerOpen
                || ChestStealer.isRateLimited()
                || blockedByMode) {
            this.pendingOffhandPlace = false;
            this.sprintWaitTicks = 0;
            isPerformingAction = false;
            this.finishSortingSprintSuppression();
            this.skipNextTick = true;
            return;
        }

        if (this.sortingSprintSuppressed && mc.player.tickCount < this.walkReadyTick) {
            mc.options.keySprint.setDown(false);
            mc.player.setSprinting(false);
            isPerformingAction = false;
            return;
        }

        if (mc.screen instanceof AbstractContainerScreen acs
                && acs.getMenu().containerId != mc.player.inventoryMenu.containerId) {
            return;
        }

        if (this.inventoryOnlySetting.getValue() && mc.screen instanceof InventoryScreen) {
            this.sprintWaitTicks++;
            if (this.sprintWaitTicks < this.sprintDelayTicksSetting.getValue().intValue()) {
                return;
            }
        }

        if (this.performInventoryAction()) {
            isPerformingAction = true;
            this.sortingIdleTicks = 0;
        } else {
            isPerformingAction = false;
            this.skipNextTick = true;
            if (this.sortingSprintSuppressed) this.sortingIdleTicks++;
        }
    }

    private boolean performInventoryAction() {
        
        
        if (!actionTimer.hasPassed(this.effectiveActionDelay())) {
            return false;
        }

        
        
        
        if (this.autoArmorEnabled()) {
            for (int i = 0; i < mc.player.getInventory().armor.size(); i++) {
                ItemStack equipped = mc.player.getInventory().armor.get(i);
                if (equipped.getItem() instanceof ArmorItem armor
                        && !equipped.isEmpty()
                        && actionTimer.hasPassed(this.effectiveActionDelay())
                        && ItemUtil.getBestArmorScore(armor.getEquipmentSlot()) > ItemUtil.getArmorScore(equipped)) {
                    
                    
                    
                    
                    
                    
                    if (!this.hasEmptyInventorySlot()) {
                        if (this.discardUselessItemForArmorSwap()) return true;
                        continue;
                    }
                    this.clickInventory(4 + (4 - i), 0, ClickType.QUICK_MOVE);
                    this.didInventoryAction = true;
                    actionTimer.reset();
                    return true;
                }
            }
            
            for (int i = 0; i < mc.player.getInventory().items.size(); i++) {
                ItemStack candidate = mc.player.getInventory().items.get(i);
                if (candidate.isEmpty() || !(candidate.getItem() instanceof ArmorItem armor)) continue;
                float candidateScore = ItemUtil.getArmorScore(candidate);
                boolean isBest = ItemUtil.getBestArmorScore(armor.getEquipmentSlot()) == candidateScore;
                boolean betterThanEquipped = ItemUtil.getEquippedArmorScore(armor.getEquipmentSlot()) < candidateScore;
                if (isBest && betterThanEquipped
                        && actionTimer.hasPassed(this.effectiveActionDelay())) {
                    int target = i < 9 ? i + 36 : i;
                    this.clickInventory(target, 0, ClickType.QUICK_MOVE);
                    this.didInventoryAction = true;
                    actionTimer.reset();
                    return true;
                }
            }
        }

        
        if (this.pendingOffhandPlace
                && actionTimer.hasPassed(this.effectiveActionDelay())) {
            this.clickInventory(45, 0, ClickType.PICKUP);
            this.didInventoryAction = true;
            this.pendingOffhandPlace = false;
            actionTimer.reset();
            return true;
        }

        
        String offhandPref = this.offhandItemSetting.getValue();
        if ("Golden Apple".equals(offhandPref)) {
            ItemStack offhand = mc.player.getInventory().offhand.get(0);
            int slot = ItemUtil.getSlot(Items.GOLDEN_APPLE);
            if (slot != -1 && actionTimer.hasPassed(this.effectiveActionDelay())) {
                if (offhand.getItem() != Items.GOLDEN_APPLE) {
                    if (this.moveToOffhand(slot)) return true;
                }
                ItemStack invStack = mc.player.getInventory().items.get(slot);
                if (offhand.getCount() + invStack.getCount() <= 64) {
                    int target = slot < 9 ? slot + 36 : slot;
                    this.clickInventory(target, 0, ClickType.PICKUP);
                    this.didInventoryAction = true;
                    this.pendingOffhandPlace = true;
                    actionTimer.reset();
                    return true;
                }
            }
        } else if ("Projectile".equals(offhandPref)) {
            ItemStack offhand = mc.player.getInventory().offhand.get(0);
            ItemStack bestProjectile = ItemUtil.getBestProjectile();
            if (bestProjectile != null) {
                int slot = ItemUtil.getSlot(bestProjectile);
                boolean shouldSwap;
                if (offhand.getItem() != Items.EGG && offhand.getItem() != Items.SNOWBALL) {
                    shouldSwap = true;
                } else {
                    shouldSwap = offhand.getCount() < bestProjectile.getCount();
                }
                if (shouldSwap && slot != -1
                        && actionTimer.hasPassed(this.effectiveActionDelay())) {
                    if (this.moveToOffhand(slot)) return true;
                }
            }
        } else if ("Fishing Rod".equals(offhandPref)) {
            ItemStack offhand = mc.player.getInventory().offhand.get(0);
            int slot = ItemUtil.getSlot(Items.FISHING_ROD);
            if (slot != -1
                    && actionTimer.hasPassed(this.effectiveActionDelay())
                    && offhand.getItem() != Items.FISHING_ROD) {
                if (this.moveToOffhand(slot)) return true;
            }
        } else if ("Block".equals(offhandPref)) {
            ItemStack offhand = mc.player.getInventory().offhand.get(0);
            ItemStack bestBlock = ItemUtil.getBestBlock();
            if (bestBlock != null) {
                int slot = ItemUtil.getSlot(bestBlock);
                boolean shouldSwap;
                if (BlockUtil.isPlaceable(offhand)) {
                    shouldSwap = offhand.getCount() < bestBlock.getCount();
                } else {
                    shouldSwap = true;
                }
                if (shouldSwap && slot != -1
                        && actionTimer.hasPassed(this.effectiveActionDelay())) {
                    if (this.moveToOffhand(slot)) return true;
                }
            }
        }

        
        if (!"Golden Apple".equals(offhandPref) && this.goldenAppleSlot() != 0) {
            if (this.swapItemToSlot(this.goldenAppleSlot() - 1, Items.GOLDEN_APPLE)) return true;
        }

        if (!this.shouldPreserveScaffoldBlocks()
                && this.blockSlot() != 0) {
            int slot = this.blockSlot() - 1;
            ItemStack current = mc.player.getInventory().items.get(slot);
            ItemStack bestBlock = ItemUtil.getBestBlock();
            if (bestBlock != null
                    && (bestBlock.getCount() > current.getCount() || !BlockUtil.isPlaceable(current))
                    && !"Block".equals(this.offhandItemSetting.getValue())
                    && this.swapToSlot(slot, bestBlock)) {
                return true;
            }
        }

        if (this.swordSlot() != 0) {
            ItemStack bestSword = ItemUtil.getBestSword();
            int slot = this.swordSlot() - 1;
            ItemStack current = mc.player.getInventory().items.get(slot);
            if (bestSword != null) {
                float currentDamage = current.getItem() instanceof SwordItem
                        ? ItemUtil.getSwordDamage(current) : 0.0f;
                float candidateDamage = ItemUtil.getSwordDamage(bestSword);
                if (candidateDamage > currentDamage && this.swapToSlot(slot, bestSword)) {
                    return true;
                }
            }
        }

        if (this.pickaxeSlot() != 0) {
            int slot = this.pickaxeSlot() - 1;
            ItemStack bestPickaxe = ItemUtil.getBestPickaxe();
            ItemStack current = mc.player.getInventory().items.get(slot);
            if (bestPickaxe != null
                    && bestPickaxe.getItem() instanceof PickaxeItem
                    && (ItemUtil.getDigSpeed(bestPickaxe) > ItemUtil.getDigSpeed(current)
                            || !(current.getItem() instanceof PickaxeItem))
                    && this.swapToSlot(slot, bestPickaxe)) {
                return true;
            }
        }

        if (this.bowSlot() != 0) {
            int slot = this.bowSlot() - 1;
            ItemStack current = mc.player.getInventory().items.get(slot);
            ItemStack bestBow;
            float bestScore;
            float currentScore;
            String bowPriority = this.bowPrioritySetting.getValue();
            if ("Crossbow".equals(bowPriority)) {
                bestBow = ItemUtil.getBestCrossbow();
                bestScore = ItemUtil.getCrossbowScore(bestBow);
                currentScore = ItemUtil.getCrossbowScore(current);
            } else if ("Punch Bow".equals(bowPriority) || "Punch".equals(bowPriority)) {
                bestBow = ItemUtil.getBestBowAlt();
                bestScore = ItemUtil.getBowScoreAlt(bestBow);
                currentScore = ItemUtil.getBowScoreAlt(current);
            } else {
                bestBow = ItemUtil.getBestBow();
                bestScore = ItemUtil.getBowScore(bestBow);
                currentScore = ItemUtil.getBowScore(current);
            }
            if (bestBow == null) {
                bestBow = ItemUtil.getBestCrossbow();
                bestScore = ItemUtil.getCrossbowScore(bestBow);
                currentScore = ItemUtil.getCrossbowScore(current);
            }
            if (bestBow == null) {
                bestBow = ItemUtil.getBestBowAlt();
                bestScore = ItemUtil.getBowScoreAlt(bestBow);
                currentScore = ItemUtil.getBowScoreAlt(current);
            }
            if (bestBow == null) {
                bestBow = ItemUtil.getBestBow();
                bestScore = ItemUtil.getBowScore(bestBow);
                currentScore = ItemUtil.getBowScore(current);
            }
            if (bestBow != null && bestScore > currentScore && this.swapToSlot(slot, bestBow)) {
                return true;
            }
        }

        if (this.axeSlot() != 0) {
            ItemStack bestAxe = ItemUtil.getBestManagedAxe();
            if (this.swapToSlot(this.axeSlot() - 1, bestAxe)) {
                return true;
            }
        }

        if (this.projectileSlot() != 0
                && this.swapToSlot(this.projectileSlot() - 1,
                        ItemUtil.getBestProjectile())) {
            return true;
        }
        if (this.pearlSlot() != 0
                && this.swapItemToSlot(this.pearlSlot() - 1, Items.ENDER_PEARL)) {
            return true;
        }
        if (this.waterBucketSlot() != 0
                && this.swapItemToSlot(this.waterBucketSlot() - 1, Items.WATER_BUCKET)) {
            return true;
        }
        if (this.slimeBallSlotSetting.getValue().intValue() != 0
                && this.swapItemToSlot(this.slimeBallSlotSetting.getValue().intValue() - 1, Items.SLIME_BALL)) {
            return true;
        }
        if (this.crystalSlotSetting.getValue().intValue() != 0
                && this.swapItemToSlot(this.crystalSlotSetting.getValue().intValue() - 1, Items.END_CRYSTAL)) {
            return true;
        }
        if (this.cobwebSlotSetting.getValue().intValue() != 0
                && this.swapItemToSlot(this.cobwebSlotSetting.getValue().intValue() - 1, Items.COBWEB)) {
            return true;
        }

        
        if (!this.shouldPreserveScaffoldBlocks()
                && ItemUtil.countBlocks() > this.maxBlocks()) {
            if (this.throwItem(ItemUtil.getWorstBlock())) return true;
        }
        if (ItemUtil.countFood() > this.maxFoodSizeSetting.getValue().intValue()) {
            if (this.throwItem(ItemUtil.getBestFoodStack())) return true;
        }
        if (ItemUtil.countFishingRods() > this.maxRodSizeSetting.getValue().intValue()) {
            if (this.throwItem(ItemUtil.getFishingRodStack())) return true;
        }
        if (ItemUtil.countItem(Items.EGG) + ItemUtil.countItem(Items.SNOWBALL)
                > this.maxProjectiles()) {
            if (this.throwItem(ItemUtil.getWorstProjectile())) return true;
        }
        if (ItemUtil.countItem(Items.ARROW) > this.maxArrowsValue()) {
            if (this.throwItem(ItemUtil.getArrowStack())) return true;
        }

        
        List<Integer> order = IntStream.range(0, mc.player.getInventory().items.size())
                .boxed().collect(Collectors.toList());
        Collections.shuffle(order);
        for (Integer idx : order) {
            ItemStack stack = mc.player.getInventory().items.get(idx);
            if (!stack.isEmpty() && !this.isUsefulItem(stack)) {
                if (this.throwItem(stack)) return true;
            }
        }
        return false;
    }

    private boolean hasEmptyInventorySlot() {
        if (mc.player == null) return false;
        for (ItemStack stack : mc.player.getInventory().items) {
            if (stack.isEmpty()) return true;
        }
        return false;
    }

    




    private boolean discardUselessItemForArmorSwap() {
        if (mc.player == null || mc.gameMode == null || !actionTimer.hasPassed(this.effectiveActionDelay())) {
            return false;
        }
        for (int i = 9; i < mc.player.getInventory().items.size(); i++) {
            ItemStack stack = mc.player.getInventory().items.get(i);
            if (!stack.isEmpty() && !this.isProtectedScaffoldBlock(stack) && !this.isUsefulItem(stack)) {
                this.clickInventory(i, 1, ClickType.THROW);
                this.didInventoryAction = true;
                actionTimer.reset();
                return true;
            }
        }
        
        
        
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().items.get(i);
            if (!stack.isEmpty() && !this.isProtectedScaffoldBlock(stack) && !this.isUsefulItem(stack)) {
                this.clickInventory(i + 36, 1, ClickType.THROW);
                this.didInventoryAction = true;
                actionTimer.reset();
                return true;
            }
        }
        return false;
    }

    private void clickInventory(int slot, int button, ClickType clickType) {
        if (mc.gameMode == null || mc.player == null) return;
        boolean silentPlayerInventory = !this.inventoryOnlySetting.getValue() && mc.screen == null;
        boolean sprintRequested = mc.player.isSprinting() || this.wasSprinting || mc.options.keySprint.isDown();
        boolean stopSprint = true;
        if (silentPlayerInventory && stopSprint && sprintRequested && !this.sortingSprintSuppressed) {
            
            
            
            
            
            this.beginSortingSprintSuppression();
            this.pendingManagedClick = new PendingInventoryClick(
                    slot, button, clickType, this.walkReadyTick);
            return;
        }
        this.executeManagedInventoryClick(slot, button, clickType);
    }

    private int effectiveActionDelay() {
        return this.actionDelaySetting.getValue().intValue();
    }

    private void executeManagedInventoryClick(int slot, int button, ClickType clickType) {
        this.managedInventoryClick = true;
        try {
            mc.gameMode.handleInventoryMouseClick(
                    mc.player.inventoryMenu.containerId, slot, button, clickType, mc.player);
            this.lastManagedClickAt = System.currentTimeMillis();
            if (this.sortingSprintSuppressed) {
                this.sortingActionSeen = true;
                this.sortingIdleTicks = 0;
            }
        } finally {
            this.managedInventoryClick = false;
        }
    }

    private boolean beginSortingSprintSuppression() {
        this.lastManagedClickAt = System.currentTimeMillis();
        this.postSortWalkTicks = 0;
        if (this.sortingSprintSuppressed || mc.player == null) return false;

        boolean queuedResume = this.pendingSprintResume;
        boolean queuedResumeKey = this.pendingSprintResumeKey;
        this.pendingSprintResume = false;
        this.pendingSprintResumeKey = false;
        this.sprintResumeTick = 0;
        this.sortingSprintSuppressed = true;
        this.sortingActionSeen = false;
        this.sortingIdleTicks = 0;
        this.resumeSprintKeyAfterSorting = queuedResumeKey || mc.options.keySprint.isDown();
        this.resumeSprintAfterSorting = queuedResume
                || this.wasSprinting
                || mc.player.isSprinting()
                || this.resumeSprintKeyAfterSorting;
        
        
        
        
        this.walkTransitionArmed = this.resumeSprintAfterSorting;
        this.walkReadyTick = mc.player.tickCount + 3;
        return this.resumeSprintAfterSorting;
    }

    private void updateSortingSprintSuppression() {
        if (!this.sortingSprintSuppressed) return;
        long grace = Math.max(250L, Math.max(
                this.effectiveActionDelay(), this.throwDelay()) + 250L);
        if (this.sortingActionSeen && System.currentTimeMillis() - this.lastManagedClickAt >= grace) {
            
            
            
            if (++this.postSortWalkTicks >= 3) {
                this.finishSortingSprintSuppression();
                return;
            }
        } else {
            this.postSortWalkTicks = 0;
        }
        if (mc.player != null) {
            mc.options.keySprint.setDown(false);
            mc.player.setSprinting(false);
        }
    }

    private void finishSortingSprintSuppression() {
        if (!this.sortingSprintSuppressed) return;
        boolean restore = this.resumeSprintAfterSorting;
        boolean restoreKey = this.resumeSprintKeyAfterSorting;
        this.sortingSprintSuppressed = false;
        this.resumeSprintAfterSorting = false;
        this.resumeSprintKeyAfterSorting = false;
        this.lastManagedClickAt = 0L;
        this.postSortWalkTicks = 0;
        this.pendingManagedClick = null;
        this.walkTransitionArmed = false;
        this.walkReadyTick = 0;
        this.sortingIdleTicks = 0;
        this.sortingActionSeen = false;
        if (restore && mc.player != null && mc.getConnection() != null) {
            
            
            
            
            
            this.pendingSprintResume = true;
            this.pendingSprintResumeKey = restoreKey;
            this.sprintResumeTick = mc.player.tickCount + 2;
            mc.options.keySprint.setDown(false);
            mc.player.setSprinting(false);
        }
    }

    private record PendingInventoryClick(int slot, int button, ClickType clickType, int scheduledTick) { }

    private boolean isPlayerOperationPacket(Packet<?> packet) {
        return packet instanceof ServerboundContainerClickPacket
                || packet instanceof ServerboundUseItemOnPacket
                || packet instanceof ServerboundUseItemPacket
                || packet instanceof ServerboundInteractPacket
                || packet instanceof ServerboundPlayerActionPacket;
    }

    private boolean moveToOffhand(int slot) {
        if (mc.gameMode == null || mc.player == null) return false;
        ItemStack sourceStack = mc.player.getInventory().items.get(slot);
        ItemStack offhandStack = mc.player.getInventory().offhand.get(0);
        if (this.isProtectedScaffoldBlock(sourceStack)
                || this.isProtectedScaffoldBlock(offhandStack)) {
            return false;
        }
        int source = slot < 9 ? slot + 36 : slot;
        this.clickInventory(source, 40, ClickType.SWAP);
        this.didInventoryAction = true;
        actionTimer.reset();
        return true;
    }

    private boolean throwItem(ItemStack stack) {
        if (mc.gameMode == null || mc.player == null) return false;
        if (!this.throwItemsEnabled() || stack == null || stack.isEmpty()) return false;
        if (this.isProtectedScaffoldBlock(stack)) return false;
        if (!actionTimer.hasPassed(this.throwDelay()) && !this.fastThrowSetting.getValue()) {
            return false;
        }
        int slot = ItemUtil.getSlot(stack);
        if (slot == -1) return false;
        int source = slot < 9 ? slot + 36 : slot;
        this.clickInventory(source, 1, ClickType.THROW);
        this.didInventoryAction = true;
        actionTimer.reset();
        return true;
    }

    private boolean swapToSlot(int targetSlot, ItemStack stack) {
        if (mc.gameMode == null || mc.player == null) return false;
        ItemStack current = mc.player.getInventory().items.get(targetSlot);
        if (stack == null || stack.isEmpty() || stack == current
                || this.isProtectedScaffoldBlock(stack)
                || this.isProtectedScaffoldBlock(current)
                || !actionTimer.hasPassed(this.effectiveActionDelay())) {
            return false;
        }
        int source = ItemUtil.getSlot(stack);
        if (source == -1) return false;
        int from = source < 9 ? source + 36 : source;
        this.clickInventory(from, targetSlot, ClickType.SWAP);
        this.didInventoryAction = true;
        actionTimer.reset();
        return true;
    }

    private boolean swapItemToSlot(int targetSlot, Item item) {
        if (mc.gameMode == null || mc.player == null) return false;
        ItemStack current = mc.player.getInventory().items.get(targetSlot);
        if (this.isProtectedScaffoldBlock(current)) return false;
        if (!actionTimer.hasPassed(this.effectiveActionDelay())) {
            return false;
        }
        int source = ItemUtil.getSlot(item);
        if (source == -1) return false;
        ItemStack sourceStack = mc.player.getInventory().items.get(source);
        if (this.isProtectedScaffoldBlock(sourceStack)) return false;
        if (current.getItem() != item
                || (current.getItem() == item && current.getCount() < sourceStack.getCount())) {
            int from = source < 9 ? source + 36 : source;
            this.clickInventory(from, targetSlot, ClickType.SWAP);
            this.didInventoryAction = true;
            actionTimer.reset();
            return true;
        }
        return false;
    }

    




    private boolean shouldPreserveScaffoldBlocks() {
        return !this.inventoryOnlySetting.getValue()
                && Scaffold.INSTANCE != null
                && Scaffold.INSTANCE.isEnabled();
    }

    private boolean isProtectedScaffoldBlock(ItemStack stack) {
        return this.shouldPreserveScaffoldBlocks()
                && stack != null
                && !stack.isEmpty()
                && stack.getItem() instanceof BlockItem;
    }

    public static int getMaxBlockSize() {
        return INSTANCE != null ? INSTANCE.maxBlocks() : 256;
    }

    public static int getMaxEggsSnowballsSize() {
        return INSTANCE != null ? INSTANCE.maxProjectiles() : 64;
    }

    public static int getMaxArrows() {
        return INSTANCE != null ? INSTANCE.maxArrowsValue() : 256;
    }

    public static int getMaxWaterBuckets() {
        return INSTANCE != null ? INSTANCE.maxWaterBucketsValue() : 1;
    }

    public static int getMaxLavaBuckets() {
        return INSTANCE != null ? INSTANCE.maxLavaBucketsValue() : 1;
    }

    public boolean isUsefulItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (ItemUtil.isWeaponItem(stack)) return true;
        if (stack.getDisplayName().getString().contains("点击使用")) return true;
        if (stack.getItem() == Items.COBWEB || stack.getItem() == Items.TNT) return true;
        if (stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof SlabBlock) return false;
        if (stack.getItem() == Items.WHEAT_SEEDS || stack.getItem() == Items.BEETROOT_SEEDS
                || stack.getItem() == Items.MELON_SEEDS || stack.getItem() == Items.PUMPKIN_SEEDS
                || stack.getItem() == Items.TORCHFLOWER_SEEDS || stack.getItem() == Items.PITCHER_POD) return false;
        if (stack.getItem() instanceof ArmorItem armor) {
            float score = ItemUtil.getArmorScore(stack);
            if (ItemUtil.getEquippedArmorScore(armor.getEquipmentSlot()) >= score) return false;
            return score >= ItemUtil.getBestArmorScore(armor.getEquipmentSlot());
        }
        if (stack.getItem() instanceof SwordItem)   return ItemUtil.getBestSword() == stack;
        if (stack.getItem() instanceof PickaxeItem) return ItemUtil.getBestPickaxe() == stack;
        if (stack.getItem() instanceof AxeItem) {
            return ItemUtil.getBestManagedAxe() == stack;
        }
        if (stack.getItem() instanceof ShovelItem)   return ItemUtil.getBestShovel() == stack;
        if (stack.getItem() instanceof CrossbowItem) return ItemUtil.getBestCrossbow() == stack;
        if (stack.getItem() instanceof BowItem && ItemUtil.isGoodBow(stack))    return ItemUtil.getBestBow() == stack;
        if (stack.getItem() instanceof BowItem && ItemUtil.isGoodBowAlt(stack)) return ItemUtil.getBestBowAlt() == stack;
        if (stack.getItem() instanceof BowItem && ItemUtil.countItem(Items.BOW) > 1) return false;
        if (stack.getItem() == Items.WATER_BUCKET && ItemUtil.countItem(Items.WATER_BUCKET) > getMaxWaterBuckets()) return false;
        if (stack.getItem() == Items.LAVA_BUCKET && ItemUtil.countItem(Items.LAVA_BUCKET)   > getMaxLavaBuckets())  return false;
        if (stack.getItem() instanceof FishingRodItem && ItemUtil.countItem(Items.FISHING_ROD) > 1) return false;
        if (stack.getItem() instanceof ItemNameBlockItem) return false;
        return ItemUtil.isUsableItem(stack);
    }

    public static boolean shouldKeepItem(ItemStack stack) {
        return INSTANCE != null ? INSTANCE.isUsefulItem(stack) : stack != null && !stack.isEmpty();
    }

}

