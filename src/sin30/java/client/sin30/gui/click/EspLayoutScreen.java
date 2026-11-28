package client.sin30.gui.click;

import client.sin30.Sin30Client;
import client.sin30.modules.impl.render.GlowESP;
import client.sin30.render.Renderer;
import client.sin30.render.esp.EspLayout;
import client.sin30.render.esp.GlowEspRenderer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.List;

/** GlowESP's drag editor, sharing ClickGUI's surfaces, typography and text positioning. */
public final class EspLayoutScreen extends Screen {
    private static final float PANEL_W = 508, PANEL_H = 408, FOOTER_H = 44;
    private final Screen parent;
    private final GlowESP module;
    private final CanvasUiDraw draw = new CanvasUiDraw();
    private List<EspLayout.Widget> widgets = List.of();
    private EspLayout.Bounds entity = new EspLayout.Bounds(0, 0, 1, 1);
    private EspLayout.Widget dragging;
    private float offsetX, offsetY;
    private LayoutButton unlock;
    private float panelX, panelY, panelW, panelH;

    public EspLayoutScreen(Screen parent, GlowESP module) {
        super(Component.literal("GlowESP layout")); this.parent = parent; this.module = module;
    }
    @Override protected void init() {
        dragging = null;
        widgets = List.of();
        panelW = Math.min(PANEL_W, width - 16);
        panelH = Math.min(PANEL_H, height - 16);
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;
        float h = Math.max(24, Math.min(164, panelH - 160));
        float centerY = panelY + UiTheme.HEADER_H + (panelH - UiTheme.HEADER_H - FOOTER_H) * .5f + 7;
        entity = new EspLayout.Bounds(width / 2f - h / 6, centerY - h / 2, h / 3, h);
        int buttonW = Math.min(100, (int)(panelW - 44) / 3), start = (width - buttonW * 3 - 12) / 2;
        int buttonY = Math.round(panelY + panelH - FOOTER_H + 12);
        addRenderableWidget(new LayoutButton("Reset", start, buttonY, buttonW, false, () -> {
            dragging = null; module.resetLayout(); updateUnlock();
        }));
        unlock = addRenderableWidget(new LayoutButton("Unlock", start + buttonW + 6, buttonY, buttonW, false, this::toggleFree));
        addRenderableWidget(new LayoutButton("Done", start + buttonW * 2 + 12, buttonY, buttonW, true, this::onClose));
        updateUnlock();
    }
    private void updateUnlock() { unlock.setMessage(Component.literal(module.freeLayout.getValue() ? "Snap to slots" : "Unlock")); }
    private void toggleFree() {
        dragging = null;
        if (!module.freeLayout.getValue()) {
            for (var widget : widgets) {
                (widget.equipment() ? module.equipmentFreeX : module.nameFreeX).setValue((widget.bounds().cx() - entity.cx()) / entity.height());
                (widget.equipment() ? module.equipmentFreeY : module.nameFreeY).setValue((widget.bounds().cy() - entity.cy()) / entity.height());
            }
        } else {
            for (var widget : widgets) (widget.equipment() ? module.equipmentZone : module.nameZone)
                    .setValue(EspLayout.zone(entity, widget.bounds().cx(), widget.bounds().cy()));
        }
        module.freeLayout.setValue(!module.freeLayout.getValue()); updateUnlock();
    }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Renderer.render(graphics, canvas -> {
            draw.begin(canvas, graphics, true);
            drawFrame(draw);
            widgets = List.of();
            if (minecraft.player != null && Sin30Client.instance != null) {
                Sin30Client.instance.getEntityPreview().draw(graphics, entity.cx(), entity.y() + entity.height(),
                        entity.height() / (minecraft.player.getBbHeight() * .72f), 0, 0, 0, module.isEnabled());
                widgets = GlowEspRenderer.drawPlayerInfo(graphics, canvas, module, minecraft.player, entity, true);
            }
            drawSelection(draw, mouseX, mouseY);
        });
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    void drawFrame(UiDraw draw) {
        draw.preparePanels();
        draw.shadow(panelX, panelY, panelW, panelH, UiTheme.RADIUS, 16, UiTheme.SHADOW);
        draw.panel(panelX, panelY, panelW, panelH, UiTheme.RADIUS, UiTheme.WINDOW, 1);
        draw.rect(panelX, panelY, panelW, UiTheme.RADIUS * 2, UiTheme.RADIUS, UiTheme.HEADER_TOP);
        draw.vertical(panelX, panelY + UiTheme.RADIUS, panelW, UiTheme.HEADER_H - UiTheme.RADIUS,
                UiTheme.HEADER_TOP, UiTheme.HEADER);
        draw.rect(panelX, panelY + UiTheme.HEADER_H - .5f, panelW, .5f, UiTheme.DIVIDER);
        draw.textMid(title.getString(), panelX + 16, panelY + UiTheme.HEADER_H / 2, UiTheme.logo(), UiTheme.LOGO);
        draw.textRightMid(module.freeLayout.getValue() ? "Free layout" : "Snap to slots", panelX + panelW - 16,
                panelY + UiTheme.HEADER_H / 2, UiTheme.small(), UiTheme.LABEL);
        if (panelH >= 260) {
            draw.textCenter("Drag the name and equipment around the player", width / 2f,
                    panelY + UiTheme.HEADER_H + 18, UiTheme.small(), UiTheme.LABEL);
        }
        if (minecraft == null || minecraft.player == null) {
            draw.textCenter("Join a world to preview", width / 2f, entity.cy(), UiTheme.label(), UiTheme.LABEL);
        }
        if (!module.names.getValue() && !module.equipment.getValue()) {
            draw.textCenter("Enable Names or Equipment to edit their layout", width / 2f,
                    panelY + panelH - FOOTER_H - 15, UiTheme.small(), UiTheme.ORANGE);
        }
        float footerY = panelY + panelH - FOOTER_H;
        draw.rect(panelX, footerY, panelW, FOOTER_H, UiTheme.RADIUS, UiTheme.FOOTER);
        draw.rect(panelX, footerY, panelW, UiTheme.RADIUS, UiTheme.FOOTER);
        draw.rect(panelX, footerY, panelW, .5f, UiTheme.DIVIDER);
    }

    void drawSelection(UiDraw draw, double mouseX, double mouseY) {
        for (var widget : widgets) {
            var b = widget.bounds();
            boolean selected = dragging != null && dragging.equipment() == widget.equipment() || b.contains(mouseX, mouseY);
            draw.outline(b.x() - 2, b.y() - 2, b.width() + 4, b.height() + 4, UiTheme.GROUP_RADIUS,
                    .5f, selected ? UiTheme.ACCENT : UiTheme.SIDE_TEXT);
        }
    }

    static final class LayoutButton extends Button {
        private final boolean primary;
        private final CanvasUiDraw draw = new CanvasUiDraw();
        private final UiMotion hover = new UiMotion(0);
        private long lastNanos;

        LayoutButton(String label, int x, int y, int width, boolean primary, Runnable action) {
            super(x, y, width, 20, Component.literal(label), button -> action.run(), DEFAULT_NARRATION);
            this.primary = primary;
        }
        @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            long now = System.nanoTime();
            float dt = lastNanos == 0 ? 1f / 60 : Math.min(.1f, (now - lastNanos) / 1e9f);
            lastNanos = now;
            Renderer.render(graphics, canvas -> {
                draw.begin(canvas, graphics, true);
                draw(draw, dt);
            });
        }
        void draw(UiDraw draw, float dt) {
            float amount = hover.toward(active && isHoveredOrFocused() ? 1 : 0, dt, 16);
            int base = primary ? UiTheme.ACCENT : UiTheme.FIELD;
            int over = primary ? UiTheme.mix(UiTheme.ACCENT, UiTheme.TITLE, .12f) : UiTheme.FIELD_HOVER;
            draw.rect(getX(), getY(), getWidth(), getHeight(), UiTheme.FIELD_RADIUS,
                    UiTheme.alpha(UiTheme.mix(base, over, amount), active ? 1 : .5f));
            if (isFocused()) draw.outline(getX(), getY(), getWidth(), getHeight(), UiTheme.FIELD_RADIUS,
                    .5f, primary ? UiTheme.TITLE : UiTheme.ACCENT);
            draw.textCenter(getMessage().getString(), getX() + getWidth() / 2f, getY() + getHeight() / 2f,
                    UiTheme.field(), !active ? UiTheme.SIDE_TEXT : primary ? 0xFF151515 : UiTheme.LABEL);
        }
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        if (button == 0) for (int i = widgets.size() - 1; i >= 0; i--) {
            var widget = widgets.get(i);
            if (!widget.bounds().contains(x, y)) continue;
            dragging = widget; offsetX = (float)x - widget.bounds().cx(); offsetY = (float)y - widget.bounds().cy(); return true;
        }
        return false;
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (dragging == null) return super.mouseDragged(x, y, button, dx, dy);
        float cx = (float)x - offsetX, cy = (float)y - offsetY;
        if (module.freeLayout.getValue()) {
            (dragging.equipment() ? module.equipmentFreeX : module.nameFreeX).setValue((cx - entity.cx()) / entity.height());
            (dragging.equipment() ? module.equipmentFreeY : module.nameFreeY).setValue((cy - entity.cy()) / entity.height());
        } else {
            int zone = EspLayout.zone(entity, cx, cy);
            (dragging.equipment() ? module.equipmentZone : module.nameZone).setValue(zone);
            if (module.nameZone.getValue().intValue() == module.equipmentZone.getValue().intValue()) {
                for (var other : widgets) if (other.equipment() != dragging.equipment()) {
                    module.equipmentFirst.setValue(dragging.equipment() ? cy < other.bounds().cy() : cy >= other.bounds().cy());
                }
            }
        }
        return true;
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if (dragging != null) { dragging = null; return true; }
        return super.mouseReleased(x, y, button);
    }
    @Override public void removed() {
        dragging = null;
        if (Sin30Client.instance != null) Sin30Client.instance.getConfigManager().saveAll();
    }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
