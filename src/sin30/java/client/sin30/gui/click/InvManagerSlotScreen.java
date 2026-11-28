package client.sin30.gui.click;

import client.sin30.Sin30Client;
import client.sin30.modules.impl.player.InvManager;
import client.sin30.render.Renderer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Full-screen nine-slot editor for InvManager's hotbar role bindings. */
public final class InvManagerSlotScreen extends Screen {
    private static final float PANEL_W = 548.0f;
    private static final float PANEL_H = 300.0f;
    private static final float FOOTER_H = 46.0f;
    private static final float SLOT_SIZE = 42.0f;
    private static final float SLOT_GAP = 8.0f;
    private static final float POPUP_W = 188.0f;
    private static final float POPUP_TITLE_H = 28.0f;
    private static final float POPUP_ITEM_H = 20.0f;

    private final Screen parent;
    private final InvManager module;
    private final CanvasUiDraw draw = new CanvasUiDraw();
    private float panelX, panelY, panelW, panelH;
    private float gridX, gridY;
    private int popupSlot = -1;
    private float popupX, popupY, popupH;

    public InvManagerSlotScreen(Screen parent, InvManager module) {
        super(Component.literal("InvManager slots"));
        this.parent = parent;
        this.module = module;
    }

    @Override
    protected void init() {
        panelW = Math.min(PANEL_W, width - 16.0f);
        panelH = Math.min(PANEL_H, height - 16.0f);
        panelX = (width - panelW) * 0.5f;
        panelY = (height - panelH) * 0.5f;
        float gridW = SLOT_SIZE * 9.0f + SLOT_GAP * 8.0f;
        gridX = panelX + (panelW - gridW) * 0.5f;
        gridY = panelY + 96.0f;
        closePopup();
    }

    private float slotX(int slot) { return gridX + slot * (SLOT_SIZE + SLOT_GAP); }

    private boolean slotHit(double x, double y, int slot) {
        return UiContext.inside(x, y, slotX(slot), gridY, SLOT_SIZE, SLOT_SIZE);
    }

    private float resetX() { return panelX + 16.0f; }
    private float doneX() { return panelX + panelW - 116.0f; }
    private float footerY() { return panelY + panelH - FOOTER_H; }

    private boolean resetHit(double x, double y) {
        return UiContext.inside(x, y, resetX(), footerY() + 13.0f, 82.0f, 20.0f);
    }

    private boolean doneHit(double x, double y) {
        return UiContext.inside(x, y, doneX(), footerY() + 13.0f, 100.0f, 20.0f);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Renderer.render(graphics, canvas -> {
            draw.begin(canvas, graphics, true);
            drawFrame(draw, mouseX, mouseY);
            if (popupSlot >= 0) drawPopup(draw, mouseX, mouseY);
        });
    }

    private void drawFrame(UiDraw draw, double mouseX, double mouseY) {
        draw.preparePanels();
        draw.shadow(panelX, panelY, panelW, panelH, UiTheme.RADIUS, 16.0f, UiTheme.SHADOW);
        draw.panel(panelX, panelY, panelW, panelH, UiTheme.RADIUS, UiTheme.WINDOW, 1.0f);
        draw.rect(panelX, panelY, panelW, UiTheme.RADIUS * 2.0f, UiTheme.RADIUS, UiTheme.HEADER_TOP);
        draw.vertical(panelX, panelY + UiTheme.RADIUS, panelW, UiTheme.HEADER_H - UiTheme.RADIUS,
                UiTheme.HEADER_TOP, UiTheme.HEADER);
        draw.rect(panelX, panelY + UiTheme.HEADER_H - 0.5f, panelW, 0.5f, UiTheme.DIVIDER);
        draw.textMid("InvManager slots", panelX + 16.0f, panelY + UiTheme.HEADER_H * 0.5f,
                UiTheme.logo(), UiTheme.LOGO);
        draw.textRightMid("Right-click a slot to choose its item", panelX + panelW - 16.0f,
                panelY + UiTheme.HEADER_H * 0.5f, UiTheme.small(), UiTheme.LABEL);

        draw.textCenter("Hotbar role bindings", panelX + panelW * 0.5f, panelY + 65.0f,
                UiTheme.label(), UiTheme.LABEL);
        for (int slot = 0; slot < 9; slot++) {
            float x = slotX(slot);
            boolean hovered = UiContext.inside(mouseX, mouseY, x, gridY, SLOT_SIZE, SLOT_SIZE);
            boolean opened = popupSlot == slot;
            int surface = hovered || opened ? UiTheme.FIELD_HOVER : UiTheme.FIELD;
            draw.rect(x, gridY, SLOT_SIZE, SLOT_SIZE, UiTheme.FIELD_RADIUS, surface);
            draw.outline(x, gridY, SLOT_SIZE, SLOT_SIZE, UiTheme.FIELD_RADIUS, 0.7f,
                    opened ? UiTheme.ACCENT : hovered ? UiTheme.LABEL : UiTheme.GROUP_BORDER);
            draw.textCenter(Integer.toString(slot + 1), x + SLOT_SIZE * 0.5f, gridY + 8.0f,
                    UiTheme.small(), UiTheme.SIDE_TEXT);
            String role = module.getSlotRole(slot);
            ItemStack preview = preview(role);
            if (!preview.isEmpty()) draw.item(preview, x + 7.0f, gridY + 12.0f, 28.0f);
            draw.textCenter(UiTheme.fit(role, UiTheme.small(), SLOT_SIZE + 14.0f),
                    x + SLOT_SIZE * 0.5f, gridY + SLOT_SIZE + 15.0f,
                    UiTheme.small(), role.equals("None") ? UiTheme.SIDE_TEXT : UiTheme.LABEL);
        }

        float fy = footerY();
        draw.rect(panelX, fy, panelW, FOOTER_H, UiTheme.RADIUS, UiTheme.FOOTER);
        draw.rect(panelX, fy, panelW, 0.5f, UiTheme.DIVIDER);
        drawButton(draw, resetX(), fy + 13.0f, 82.0f, 20.0f, "Reset", false,
                UiContext.inside(mouseX, mouseY, resetX(), fy + 13.0f, 82.0f, 20.0f));
        drawButton(draw, doneX(), fy + 13.0f, 100.0f, 20.0f, "Done", true,
                UiContext.inside(mouseX, mouseY, doneX(), fy + 13.0f, 100.0f, 20.0f));
    }

    private void drawButton(UiDraw draw, float x, float y, float w, float h, String label,
                            boolean primary, boolean hovered) {
        int base = primary ? UiTheme.ACCENT : UiTheme.FIELD;
        int over = primary ? UiTheme.mix(UiTheme.ACCENT, UiTheme.TITLE, 0.12f) : UiTheme.FIELD_HOVER;
        draw.rect(x, y, w, h, UiTheme.FIELD_RADIUS, hovered ? over : base);
        draw.textCenter(label, x + w * 0.5f, y + h * 0.5f, UiTheme.field(),
                primary ? 0xFF151515 : UiTheme.LABEL);
    }

    private void drawPopup(UiDraw draw, double mouseX, double mouseY) {
        String[] roles = InvManager.slotRoles();
        popupH = POPUP_TITLE_H + roles.length * POPUP_ITEM_H + 4.0f;
        float heightLimit = Math.max(8.0f, height - 8.0f);
        float visibleH = Math.min(popupH, heightLimit);
        draw.shadow(popupX, popupY, POPUP_W, visibleH, UiTheme.GROUP_RADIUS, 10.0f, UiTheme.SHADOW);
        draw.panel(popupX, popupY, POPUP_W, visibleH, UiTheme.GROUP_RADIUS, UiTheme.POPUP, 1.0f);
        draw.outline(popupX, popupY, POPUP_W, visibleH, UiTheme.GROUP_RADIUS, 0.5f, UiTheme.POPUP_BORDER);
        try (UiDraw.Scope clip = draw.clip(popupX, popupY, POPUP_W, visibleH)) {
            draw.textMid("Slot " + (popupSlot + 1), popupX + 10.0f, popupY + POPUP_TITLE_H * 0.5f,
                    UiTheme.title(), UiTheme.TITLE);
            for (int i = 0; i < roles.length; i++) {
                float y = popupY + POPUP_TITLE_H + i * POPUP_ITEM_H;
                boolean hot = UiContext.inside(mouseX, mouseY, popupX, y, POPUP_W, POPUP_ITEM_H);
                if (hot) draw.rect(popupX + 4.0f, y, POPUP_W - 8.0f, POPUP_ITEM_H,
                        UiTheme.FIELD_RADIUS, UiTheme.FIELD_HOVER);
                ItemStack item = preview(roles[i]);
                if (!item.isEmpty()) draw.item(item, popupX + 7.0f, y + 2.0f, 16.0f);
                draw.textMid(roles[i], popupX + 30.0f, y + POPUP_ITEM_H * 0.5f,
                        UiTheme.label(), roles[i].equals(module.getSlotRole(popupSlot))
                                ? UiTheme.ACCENT : UiTheme.LABEL);
            }
        }
    }

    private void openPopup(int slot, double x, double y) {
        popupSlot = slot;
        popupH = POPUP_TITLE_H + InvManager.slotRoles().length * POPUP_ITEM_H + 4.0f;
        popupX = (float)Math.max(4.0d, Math.min(x, width - POPUP_W - 4.0d));
        popupY = (float)Math.max(4.0d, Math.min(y, height - Math.min(popupH, height - 8.0f) - 4.0d));
    }

    private void closePopup() {
        popupSlot = -1;
        popupX = popupY = popupH = 0.0f;
    }

    private boolean popupHit(double x, double y) {
        return popupSlot >= 0 && UiContext.inside(x, y, popupX, popupY, POPUP_W,
                Math.min(popupH, height - 8.0f));
    }

    private void clickPopup(double x, double y) {
        int index = (int)((y - popupY - POPUP_TITLE_H) / POPUP_ITEM_H);
        String[] roles = InvManager.slotRoles();
        if (y < popupY + POPUP_TITLE_H || index < 0 || index >= roles.length) return;
        module.setSlotRole(popupSlot, roles[index]);
        closePopup();
    }

    private static ItemStack preview(String role) {
        return switch (role == null ? "None" : role) {
            case "Sword" -> new ItemStack(Items.IRON_SWORD);
            case "Blocks" -> new ItemStack(Items.STONE);
            case "Axe" -> new ItemStack(Items.IRON_AXE);
            case "Pickaxe" -> new ItemStack(Items.IRON_PICKAXE);
            case "Bow" -> new ItemStack(Items.BOW);
            case "Water Bucket" -> new ItemStack(Items.WATER_BUCKET);
            case "Ender Pearl" -> new ItemStack(Items.ENDER_PEARL);
            case "Golden Apple" -> new ItemStack(Items.GOLDEN_APPLE);
            case "Eggs & Snowballs" -> new ItemStack(Items.SNOWBALL);
            case "Slime Ball" -> new ItemStack(Items.SLIME_BALL);
            case "Crystal" -> new ItemStack(Items.END_CRYSTAL);
            case "Cobweb" -> new ItemStack(Items.COBWEB);
            default -> ItemStack.EMPTY;
        };
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (popupSlot >= 0) {
            if (button == 0 && popupHit(x, y)) { clickPopup(x, y); return true; }
            if (button == 1 && popupHit(x, y)) return true;
            closePopup();
        }
        if (button == 0 && resetHit(x, y)) { module.resetSlotRoles(); return true; }
        if (button == 0 && doneHit(x, y)) { onClose(); return true; }
        if (button == 1) {
            for (int slot = 0; slot < 9; slot++) if (slotHit(x, y, slot)) {
                openPopup(slot, x, y); return true;
            }
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            if (popupSlot >= 0) { closePopup(); return true; }
            onClose(); return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
            onClose(); return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void removed() {
        closePopup();
        if (Sin30Client.instance != null) Sin30Client.instance.getConfigManager().saveAll();
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public boolean isPauseScreen() { return false; }
}
