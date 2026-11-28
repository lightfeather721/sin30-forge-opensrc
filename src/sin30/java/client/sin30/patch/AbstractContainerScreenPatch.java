package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.lwjgl.glfw.GLFW;
import client.sin30.ClientBase;
import client.sin30.modules.impl.player.ShiftDrag;
import client.sin30.utils.misc.ReflectionUtil;






@Patch(AbstractContainerScreen.class)
public class AbstractContainerScreenPatch extends ClientBase {
    private static AbstractContainerScreen<?> dragScreen;
    private static int lastDraggedSlot = -1;

    @Inject(method = "mouseClicked", desc = "(DDI)Z", at = @At(At.Type.HEAD))
    public static void onMouseClicked(AbstractContainerScreen<?> screen,
                                      double mouseX, double mouseY, int button,
                                      CallbackInfo callbackInfo) {
        clearIfNotShiftDrag(screen, button);
        if (button != GLFW.GLFW_MOUSE_BUTTON_1 || !isShiftDown() || !isEnabled()) {
            return;
        }
        dragScreen = screen;
        Slot slot = findSlot(screen, mouseX, mouseY);
        lastDraggedSlot = slot == null ? -1 : slot.index;
    }

    @Inject(method = "mouseDragged", desc = "(DDIDD)Z", at = @At(At.Type.HEAD))
    public static void onMouseDragged(AbstractContainerScreen<?> screen,
                                      double mouseX, double mouseY, int button,
                                      double dragX, double dragY,
                                      CallbackInfo callbackInfo) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_1 || !isShiftDown() || !isEnabled()) {
            clearDragState();
            return;
        }
        if (dragScreen != screen) {
            dragScreen = screen;
            lastDraggedSlot = -1;
        }
        Slot slot = findSlot(screen, mouseX, mouseY);
        if (slot == null || slot.index == lastDraggedSlot || !slot.hasItem()
                || mc.gameMode == null || mc.player == null) {
            return;
        }
        mc.gameMode.handleInventoryMouseClick(screen.getMenu().containerId,
                slot.index, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, mc.player);
        lastDraggedSlot = slot.index;
    }

    @Inject(method = "mouseReleased", desc = "(DDI)Z", at = @At(At.Type.HEAD))
    public static void onMouseReleased(AbstractContainerScreen<?> screen,
                                       double mouseX, double mouseY, int button,
                                       CallbackInfo callbackInfo) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_1) {
            clearDragState();
        }
    }

    private static boolean isEnabled() { return ShiftDrag.INSTANCE != null && ShiftDrag.INSTANCE.isEnabled(); }

    private static boolean isShiftDown() {
        if (mc == null || mc.getWindow() == null) return false;
        long window = mc.getWindow().getWindow();
        return InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_SHIFT)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_SHIFT);
    }

    private static Slot findSlot(AbstractContainerScreen<?> screen, double mouseX, double mouseY) {
        try {
            int left = ((Number) ReflectionUtil.getInstanceField(screen, "leftPos")).intValue();
            int top = ((Number) ReflectionUtil.getInstanceField(screen, "topPos")).intValue();
            for (Slot slot : screen.getMenu().slots) {
                double x = left + slot.x;
                double y = top + slot.y;
                if (mouseX >= x - 1.0 && mouseX < x + 17.0
                        && mouseY >= y - 1.0 && mouseY < y + 17.0) {
                    return slot;
                }
            }
        } catch (RuntimeException ignored) {
            
        }
        return null;
    }

    private static void clearIfNotShiftDrag(AbstractContainerScreen<?> screen, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_1 || dragScreen != screen || !isShiftDown() || !isEnabled()) {
            clearDragState();
        }
    }

    private static void clearDragState() {
        dragScreen = null;
        lastDraggedSlot = -1;
    }
}
