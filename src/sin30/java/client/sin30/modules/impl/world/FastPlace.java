package client.sin30.modules.impl.world;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.LingeringPotionItem;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.SplashPotionItem;
import net.minecraft.world.item.TridentItem;
import client.sin30.event.impl.TickEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.MultiSelectSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.utils.animation.Timer;
import client.sin30.utils.misc.ReflectionUtil;
import client.sin30.event.EventTarget;

public class FastPlace
extends Module {
    private final NumberSetting delay = new NumberSetting("Delay", 0, 0, 500, 10);
    private final MultiSelectSetting itemTypes = new MultiSelectSetting("Item Types", "Blocks", "Throwables").withDefaults("Blocks");
    private final Timer placeTimer = new Timer();

    public FastPlace() {
        super("FastPlace", Category.WORLD);
    }

    @EventTarget
    public void onTick(TickEvent tickEvent) {
        if (mc == null || mc.player == null) {
            return;
        }
        LocalPlayer localPlayer = mc.player;
        ItemStack mainHand = localPlayer.getMainHandItem();
        ItemStack offHand = localPlayer.getOffhandItem();
        if (mainHand.isEmpty() && offHand.isEmpty()) {
            return;
        }
        if (!this.placeTimer.hasPassed(this.delay.getValue().longValue())) {
            return;
        }
        boolean shouldFastPlace = this.supportsFastPlace(mainHand)
            || this.supportsFastPlace(offHand);
        if (shouldFastPlace) {
            try {
                ReflectionUtil.setRightClickDelay(0);
                this.placeTimer.reset();
            } catch (Exception exception) {
                
            }
        }
    }

    private boolean supportsFastPlace(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        return this.itemTypes.isSelected("Blocks") && item instanceof BlockItem
            || this.itemTypes.isSelected("Throwables") && this.isThrowable(item);
    }

    private boolean isThrowable(Item item) {
        return item instanceof SnowballItem || item instanceof EggItem || item instanceof EnderpearlItem || item instanceof SplashPotionItem || item instanceof LingeringPotionItem || item instanceof FishingRodItem || item instanceof TridentItem;
    }
}
