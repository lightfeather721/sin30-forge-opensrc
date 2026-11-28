package client.sin30.gui.click;

import client.sin30.Sin30Client;
import client.sin30.hud.HudLayout;
import client.sin30.hud.HudLayout.Type;
import client.sin30.hud.HudRenderer;
import client.sin30.modules.impl.render.Hud;
import client.sin30.render.Renderer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.List;
import java.util.function.LongSupplier;

/** Full-screen HUD workspace. The game remains visible; editor chrome shares ClickGUI's theme. */
public final class HudEditorScreen extends Screen {
    private enum Menu { NONE, WIDGET, ADD, CATALOG, SIZE }
    private static final float MENU_W = 180, MENU_TITLE_H = 26, ITEM_H = 24;
    private final Screen parent;
    private final Hud module;
    private final Type focus;
    private final CanvasUiDraw draw = new CanvasUiDraw();
    private List<HudRenderer.Widget> widgets = List.of();
    private Type selected, dragging;
    private float offsetX, offsetY, addX, addY;
    private boolean resizing;
    private Menu menu = Menu.NONE;
    private float menuX, menuY, menuW, menuH;
    private float catalogScroll;
    private record MenuSurface(Menu menu, Type selected, float x, float y, float width, float height) { }
    private final CardTransition<MenuSurface> menuMotion = new CardTransition<>();
    private final LongSupplier clock;

    public HudEditorScreen(Screen parent, Hud module) {
        this(parent, module, System::nanoTime, null);
    }
    public HudEditorScreen(Screen parent, Hud module, Type focus) {
        this(parent, module, System::nanoTime, focus);
    }
    HudEditorScreen(Screen parent, Hud module, LongSupplier clock) {
        this(parent, module, clock, null);
    }
    HudEditorScreen(Screen parent, Hud module, LongSupplier clock, Type focus) {
        super(Component.literal("Edit HUD")); this.parent = parent; this.module = module; this.clock = clock; this.focus = focus;
    }
    @Override protected void init() {
        selected = focus; dragging = null; resizing = false; menu = Menu.NONE;
        menuMotion.clear();
        refresh();
    }
    private void refresh() { widgets = HudRenderer.arrange(module.layout(), HudRenderer.notices(true), width, height, true); }
    private HudRenderer.Widget widget(Type type) {
        return widgets.stream().filter(widget -> widget.type() == type).findFirst().orElse(null);
    }
    private HudRenderer.Widget hit(double x, double y) {
        for (int i = widgets.size() - 1; i >= 0; i--) if (widgets.get(i).bounds().contains(x, y)) return widgets.get(i);
        return null;
    }
    private float toolbarW() { return Math.min(680, width - 16); }
    private float toolbarX() { return (width - toolbarW()) / 2; }
    private float toolbarY() { return height - 42; }
    private boolean doneHit(double x, double y) {
        return UiContext.inside(x, y, toolbarX() + toolbarW() - 66, toolbarY() + 7, 58, 20);
    }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Renderer.render(graphics, canvas -> {
            draw.begin(canvas, graphics, true);
            drawFrame(draw, mouseX, mouseY);
        });
    }
    void drawFrame(UiDraw draw, double mouseX, double mouseY) {
        refresh();
        draw.preparePanels();
        for (var widget : widgets) {
            draw.hud(widget);
            var b = widget.bounds();
            boolean active = selected == widget.type() || b.contains(mouseX, mouseY);
            draw.outline(b.x() - 2, b.y() - 2, b.width() + 4, b.height() + 4, UiTheme.FIELD_RADIUS, .6f,
                    active ? UiTheme.ACCENT : UiTheme.SIDE_TEXT);
            if (active) {
                float labelY = b.y() >= 18 ? b.y() - 9 : b.y() + b.height() + 9;
                draw.textMid(widget.type().label, b.x(), labelY, UiTheme.small(), UiTheme.LABEL);
            }
        }
        if (widgets.isEmpty()) draw.textCenter("Right-click to add a HUD", width / 2f, height / 2f,
                UiTheme.label(), UiTheme.LABEL);
        float tx = toolbarX(), ty = toolbarY(), tw = toolbarW();
        draw.panel(tx, ty, tw, 34, UiTheme.RADIUS, UiTheme.WINDOW, 1);
        draw.textMid(module.isEnabled() ? "HUD editor" : "HUD editor · disabled", tx + 12, ty + 17,
                UiTheme.title(), module.isEnabled() ? UiTheme.TITLE : UiTheme.ORANGE);
        if (tw >= 550) draw.textCenter("Drag to move · Right-click for options", tx + tw / 2, ty + 17,
                UiTheme.small(), UiTheme.LABEL);
        draw.rect(tx + tw - 66, ty + 7, 58, 20, UiTheme.FIELD_RADIUS,
                doneHit(mouseX, mouseY) ? UiTheme.mix(UiTheme.ACCENT, UiTheme.TITLE, .12f) : UiTheme.ACCENT);
        draw.textCenter("Done", tx + tw - 37, ty + 17, UiTheme.field(), 0xFF151515);
        var popup = sampleMenu();
        if (popup != null && popup.visibility() > .001f)
            drawMenu(draw, menu == Menu.NONE ? Double.NaN : mouseX,
                    menu == Menu.NONE ? Double.NaN : mouseY, popup.content(), popup.visibility());
    }
    private void open(Menu next, float x, float y) {
        menu = next;
        menuW = Math.min(MENU_W, width - 8);
        menuH = next == Menu.SIZE ? 94 : MENU_TITLE_H + (next == Menu.ADD ? 1 : next == Menu.CATALOG ? HudLayout.editableTypes().size() : 2) * ITEM_H + 4;
        if (next == Menu.CATALOG) { menuH = Math.min(menuH, height - 8); catalogScroll = 0; }
        menuX = Math.max(4, Math.min(x, width - menuW - 4));
        menuY = Math.max(4, Math.min(y, height - menuH - 4));
        sampleMenu();
    }
    private CardTransition.Frame<MenuSurface> sampleMenu() {
        return menuMotion.sample(menu == Menu.NONE ? null
                : new MenuSurface(menu, selected, menuX, menuY, menuW, menuH), this, clock.getAsLong());
    }
    private void closeMenu() { menu = Menu.NONE; resizing = false; sampleMenu(); }
    private boolean menuHit(double x, double y) {
        var popup = sampleMenu();
        return menu != Menu.NONE && popup != null && popup.visibility() > .001f
                && UiContext.inside(x, y, menuX, menuY, menuW, menuH * popup.visibility());
    }
    private void drawMenu(UiDraw draw, double mouseX, double mouseY, MenuSurface surface, float visibility) {
        Menu menu = surface.menu(); Type selected = surface.selected();
        float menuX = surface.x(), menuY = surface.y(), menuW = surface.width(), menuH = surface.height();
        float height = menuH * visibility;
        try (var scope = draw.push()) {
            draw.opacity(visibility);
            draw.shadow(menuX, menuY, menuW, height, UiTheme.GROUP_RADIUS, 10, UiTheme.SHADOW);
            draw.panel(menuX, menuY, menuW, height, UiTheme.GROUP_RADIUS, UiTheme.POPUP, 1);
            draw.outline(menuX, menuY, menuW, height, UiTheme.GROUP_RADIUS, .5f, UiTheme.POPUP_BORDER);
            try (var clip = draw.clip(menuX, menuY, menuW, height)) {
                String title = switch (menu) {
                    case WIDGET -> selected.label;
                    case SIZE -> "Resize · " + selected.label;
                    default -> "HUD";
                };
                draw.textMid(title, menuX + 10, menuY + MENU_TITLE_H / 2, UiTheme.title(), UiTheme.TITLE);
                if (menu == Menu.SIZE) {
                    float y = menuY + 29;
                    for (int i = 0; i < 3; i++) {
                        float x = i == 0 ? menuX + 10 : i == 1 ? menuX + 38 : menuX + menuW - 34;
                        float w = i == 1 ? menuW - 76 : 24;
                        boolean hot = UiContext.inside(mouseX, mouseY, x, y, w, 20);
                        draw.rect(x, y, w, 20, UiTheme.FIELD_RADIUS, hot ? UiTheme.FIELD_HOVER : UiTheme.FIELD);
                        String text = i == 0 ? "−" : i == 2 ? "+" : Math.round(module.layout().entry(selected).scale() * 100) + "%";
                        draw.textCenter(text, x + w / 2, y + 10, UiTheme.field(), UiTheme.LABEL);
                    }
                    float x = menuX + 12, sy = menuY + 63, w = menuW - 24;
                    float fraction = (module.layout().entry(selected).scale() - HudLayout.MIN_SCALE) / (HudLayout.MAX_SCALE - HudLayout.MIN_SCALE);
                    draw.rect(x, sy, w, 8, 3, UiTheme.FIELD);
                    draw.rect(x, sy, Math.max(3, w * fraction), 8, 3, UiTheme.ACCENT);
                    draw.rect(x + w * fraction - 2, sy - 2, 4, 12, 2, UiTheme.TITLE);
                    draw.textCenter("Click the percentage to reset", menuX + menuW / 2, menuY + 83, UiTheme.small(), UiTheme.LABEL);
                    return;
                }
                String[] options = switch (menu) {
                    case WIDGET -> new String[]{"Delete", "Resize"};
                    case ADD -> new String[]{"Add HUD"};
                    default -> HudLayout.editableTypes().stream().map(type -> type.label).toArray(String[]::new);
                };
                var catalogTypes = HudLayout.editableTypes();
                try (var items = draw.clip(menuX, menuY + MENU_TITLE_H, menuW, menuH - MENU_TITLE_H - 4)) {
                    for (int i = 0; i < options.length; i++) {
                        float y = menuY + MENU_TITLE_H + i * ITEM_H - (menu == Menu.CATALOG ? catalogScroll : 0);
                        boolean added = menu == Menu.CATALOG && module.layout().entry(catalogTypes.get(i)).visible();
                        boolean hot = !added && UiContext.inside(mouseX, mouseY, menuX, y, menuW, ITEM_H);
                        if (hot) draw.rect(menuX + 4, y, menuW - 8, ITEM_H, UiTheme.FIELD_RADIUS, UiTheme.FIELD_HOVER);
                        draw.textMid(options[i], menuX + 10, y + ITEM_H / 2, UiTheme.label(),
                                added ? UiTheme.SIDE_TEXT : menu == Menu.WIDGET && i == 0 ? UiTheme.ACCENT : UiTheme.LABEL);
                        if (added) draw.textRightMid("Added", menuX + menuW - 10, y + ITEM_H / 2, UiTheme.small(), UiTheme.SIDE_TEXT);
                    }
                }
            }
        }
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (menuHit(x, y)) {
            if (button == 0) clickMenu(x, y);
            else if (button == 1) closeMenu();
            return true;
        }
        closeMenu();
        if (button == 0 && doneHit(x, y)) { onClose(); return true; }
        if (UiContext.inside(x, y, toolbarX(), toolbarY(), toolbarW(), 34)) return true;
        var widget = hit(x, y);
        selected = widget == null ? null : widget.type();
        if (button == 1) {
            dragging = null;
            addX = (float)x; addY = (float)y;
            open(widget == null ? Menu.ADD : Menu.WIDGET, (float)x, (float)y);
            return true;
        }
        if (button == 0 && widget != null) {
            dragging = widget.type(); offsetX = (float)x - widget.bounds().x(); offsetY = (float)y - widget.bounds().y();
            return true;
        }
        return false;
    }
    private void clickMenu(double x, double y) {
        if (menu == Menu.SIZE) {
            if (UiContext.inside(x, y, menuX + 10, menuY + 29, menuW - 20, 20)) {
                float scale = module.layout().entry(selected).scale();
                resize(x < menuX + 34 ? scale - .05f : x >= menuX + menuW - 34 ? scale + .05f : 1);
            } else if (UiContext.inside(x, y, menuX + 8, menuY + 56, menuW - 16, 22)) {
                resizing = true; resizeAt(x);
            }
            return;
        }
        int index = (int)((y - menuY - MENU_TITLE_H + (menu == Menu.CATALOG ? catalogScroll : 0)) / ITEM_H);
        if (y < menuY + MENU_TITLE_H || index < 0) return;
        if (menu == Menu.WIDGET && index < 2) {
            if (index == 0) { closeMenu(); module.layout().remove(selected); selected = null; refresh(); }
            else open(Menu.SIZE, menuX, menuY);
        } else if (menu == Menu.ADD && index == 0) open(Menu.CATALOG, menuX, menuY);
        else if (menu == Menu.CATALOG && index < HudLayout.editableTypes().size()) {
            Type type = HudLayout.editableTypes().get(index);
            if (module.layout().entry(type).visible()) return;
            var size = HudRenderer.size(type, HudRenderer.notices(true), width, module.layout().entry(type).scale());
            module.layout().add(type, size, width, height, addX, addY);
            closeMenu(); selected = type; refresh();
        }
    }
    private void resizeAt(double x) {
        float t = Math.max(0, Math.min(1, ((float)x - menuX - 12) / (menuW - 24)));
        resize(HudLayout.MIN_SCALE + t * (HudLayout.MAX_SCALE - HudLayout.MIN_SCALE));
    }
    private void resize(float scale) {
        var widget = widget(selected);
        if (widget == null) return;
        module.layout().resize(selected, widget.size(), width, height, scale); refresh();
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != 0) return false;
        if (resizing) { resizeAt(x); return true; }
        var widget = widget(dragging);
        if (widget == null) return false;
        module.layout().move(dragging, widget.size(), width, height, (float)x - offsetX, (float)y - offsetY);
        refresh(); return true;
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button != 0) return false;
        boolean used = dragging != null || resizing;
        dragging = null; resizing = false; return used;
    }
    @Override public boolean mouseScrolled(double x, double y, double amount) {
        if (menu == Menu.CATALOG && menuHit(x, y)) {
            float max = Math.max(0, HudLayout.editableTypes().size() * ITEM_H - (menuH - MENU_TITLE_H - 4));
            catalogScroll = Math.max(0, Math.min(max, catalogScroll - (float)amount * ITEM_H));
            return true;
        }
        if (menu != Menu.SIZE || !menuHit(x, y)) return false;
        resize(module.layout().entry(selected).scale() + (float)Math.signum(amount) * .05f); return true;
    }
    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && menu != Menu.NONE) { closeMenu(); return true; }
        if (key == GLFW.GLFW_KEY_DELETE && selected != null) {
            closeMenu(); module.layout().remove(selected); selected = dragging = null; refresh(); return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { onClose(); return true; }
        return super.keyPressed(key, scanCode, modifiers);
    }
    @Override public void removed() {
        dragging = null; resizing = false; menu = Menu.NONE;
        menuMotion.clear();
        if (Sin30Client.instance != null) Sin30Client.instance.getConfigManager().saveAll();
    }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
