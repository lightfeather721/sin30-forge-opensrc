package client.sin30.gui.click;

import client.sin30.Sin30Client;
import client.sin30.hud.HudLayout;
import client.sin30.hud.HudRenderer;
import client.sin30.modules.impl.render.Hud;
import client.sin30.modules.impl.render.TargetHUD;
import client.sin30.render.Renderer;
import client.sin30.render.esp.EspLayout;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

    /** World-position editor for the complete TargetHUD card, including its avatar. */
public final class TargetHudLayoutScreen extends Screen {
    private static final float PANEL_W = 508.0f;
    private static final float PANEL_H = 408.0f;
    private static final float FOOTER_H = 44.0f;

    private final Screen parent;
    private final TargetHUD module;
    private final CanvasUiDraw draw = new CanvasUiDraw();

    private HudLayout.Bounds entity = new HudLayout.Bounds(0, 0, 1, 1, 1);
    private HudLayout.Bounds card = new HudLayout.Bounds(0, 0, TargetHudCard.TOTAL_WIDTH, TargetHudCard.HEIGHT, 1);
    private float panelX, panelY, panelW, panelH;
    private float entityHeight;
    private float defaultCardX, defaultCardY;
    private float dragOffsetX, dragOffsetY;
    private boolean dragging;
    private float cardWidth, cardHeight, hudScale;
    private EspLayoutScreen.LayoutButton unlock;

    public TargetHudLayoutScreen(Screen parent, TargetHUD module) {
        super(Component.literal("TargetHUD layout"));
        this.parent = parent;
        this.module = module;
    }

    @Override
    protected void init() {
        dragging = false;
        panelW = Math.min(PANEL_W, width - 16.0f);
        panelH = Math.min(PANEL_H, height - 16.0f);
        panelX = (width - panelW) * 0.5f;
        panelY = (height - panelH) * 0.5f;

        entityHeight = Math.max(24.0f, Math.min(164.0f, panelH - 160.0f));
        float centerY = panelY + UiTheme.HEADER_H
                + (panelH - UiTheme.HEADER_H - FOOTER_H) * 0.5f + 7.0f;
        float entityCenterX = width * 0.5f;
        entity = new HudLayout.Bounds(entityCenterX - entityHeight / 6.0f,
                centerY - entityHeight * 0.5f, entityHeight / 3.0f, entityHeight, 1.0f);

        updateHudScale();
        int buttonW = Math.min(100, (int) (panelW - 44.0f) / 3);
        int start = (width - buttonW * 3 - 12) / 2;
        int buttonY = Math.round(panelY + panelH - FOOTER_H + 12.0f);
        addRenderableWidget(new EspLayoutScreen.LayoutButton("Reset", start, buttonY, buttonW, false,
                () -> {
                    dragging = false;
                    module.resetWorldLayout();
                    updateUnlock();
                    updateCardBounds();
                }));
        unlock = addRenderableWidget(new EspLayoutScreen.LayoutButton("Unlock", start + buttonW + 6,
                buttonY, buttonW, false, this::toggleFree));
        addRenderableWidget(new EspLayoutScreen.LayoutButton("Done", start + buttonW * 2 + 12, buttonY,
                buttonW, true, this::onClose));
        updateUnlock();
        updateCardBounds();
    }

    private void updateHudScale() {
        Hud hud = Hud.active();
        float requested = hud == null ? 1.0f
                : hud.layout().entry(HudLayout.Type.TARGET_HUD).scale();
        float widthLimit = TargetHudCard.TOTAL_WIDTH <= 0.0f ? requested : width / TargetHudCard.TOTAL_WIDTH;
        float heightLimit = TargetHudCard.HEIGHT <= 0.0f ? requested : height / TargetHudCard.HEIGHT;
        hudScale = Math.max(0.001f, Math.min(requested, Math.min(widthLimit, heightLimit)));
        cardWidth = TargetHudCard.TOTAL_WIDTH * hudScale;
        cardHeight = TargetHudCard.HEIGHT * hudScale;
    }

    private void updateUnlock() {
        if (unlock != null) {
            unlock.setMessage(Component.literal(module.worldFreeLayout.getValue() ? "Snap to slots" : "Unlock"));
        }
    }

    private void toggleFree() {
        dragging = false;
        if (module.worldFreeLayout.getValue()) {
            int zone = zoneAt(card.x() + card.width() * 0.5f,
                    card.y() + card.height() * 0.5f);
            module.worldZone.setValue(zone);
            module.worldFreeLayout.setValue(false);
            snapToZone(zone);
        } else {
            module.worldFreeLayout.setValue(true);
        }
        updateUnlock();
        updateCardBounds();
    }

    private void updateCardBounds() {
        updateHudScale();
        float entityCenterX = entity.x() + entity.width() * 0.5f;
        float entityTopY = entity.y();
        defaultCardX = entityCenterX - cardWidth * 0.5f;
        defaultCardY = entityTopY - cardHeight - 8.0f;
        if (!module.worldFreeLayout.getValue()) {
            int zone = module.worldZone.getValue().intValue();
            float[] origin = snappedOrigin(zone);
            module.worldOffsetX.setValue((origin[0] - defaultCardX) / entityHeight);
            module.worldOffsetY.setValue((origin[1] - defaultCardY) / entityHeight);
            card = new HudLayout.Bounds(origin[0], origin[1], cardWidth, cardHeight, hudScale);
            return;
        }
        float offsetX = module.worldOffsetX.getValue().floatValue() * entityHeight;
        float offsetY = module.worldOffsetY.getValue().floatValue() * entityHeight;
        card = new HudLayout.Bounds(defaultCardX + offsetX, defaultCardY + offsetY,
                cardWidth, cardHeight, hudScale);
    }

    private float[] snappedOrigin(int zone) {
        float entityCenterX = entity.x() + entity.width() * 0.5f;
        float entityCenterY = entity.y() + entity.height() * 0.5f;
        return switch (zone) {
            case EspLayout.LEFT -> new float[]{entity.x() - cardWidth - 8.0f, entityCenterY - cardHeight * 0.5f};
            case EspLayout.RIGHT -> new float[]{entity.x() + entity.width() + 8.0f, entityCenterY - cardHeight * 0.5f};
            case EspLayout.BOTTOM -> new float[]{entityCenterX - cardWidth * 0.5f, entity.y() + entity.height() + 8.0f};
            default -> new float[]{entityCenterX - cardWidth * 0.5f, entity.y() - cardHeight - 8.0f};
        };
    }

    private int zoneAt(float x, float y) {
        EspLayout.Bounds target = new EspLayout.Bounds(entity.x(), entity.y(), entity.width(), entity.height());
        return EspLayout.zone(target, x, y);
    }

    private void snapToZone(int zone) {
        zone = Math.max(EspLayout.TOP, Math.min(EspLayout.BOTTOM, zone));
        module.worldZone.setValue(zone);
        float[] origin = snappedOrigin(zone);
        module.worldOffsetX.setValue((origin[0] - defaultCardX) / entityHeight);
        module.worldOffsetY.setValue((origin[1] - defaultCardY) / entityHeight);
        updateCardBounds();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        updateCardBounds();
        Renderer.render(graphics, canvas -> {
            draw.begin(canvas, graphics, true);
            drawFrame(draw);
            if (minecraft != null && minecraft.player != null && Sin30Client.instance != null) {
                Sin30Client.instance.getEntityPreview().draw(graphics,
                        entity.x() + entity.width() * 0.5f, entity.y() + entity.height(),
                        entity.height() / (minecraft.player.getBbHeight() * 0.72f),
                        0, 0, 0, module.isEnabled());
            }
            HudRenderer.Widget widget = new HudRenderer.Widget(HudLayout.Type.TARGET_HUD,
                    TargetHudCard.size(), card, List.of());
            draw.hud(widget);
            boolean hovered = card.contains(mouseX, mouseY);
            draw.outline(card.x() - 2.0f, card.y() - 2.0f, card.width() + 4.0f,
                    card.height() + 4.0f, UiTheme.GROUP_RADIUS, 0.7f,
                    dragging || hovered ? UiTheme.ACCENT : UiTheme.SIDE_TEXT);
        });
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    void drawFrame(UiDraw draw) {
        draw.preparePanels();
        draw.shadow(panelX, panelY, panelW, panelH, UiTheme.RADIUS, 16.0f, UiTheme.SHADOW);
        draw.panel(panelX, panelY, panelW, panelH, UiTheme.RADIUS, UiTheme.WINDOW, 1.0f);
        draw.rect(panelX, panelY, panelW, UiTheme.RADIUS * 2.0f, UiTheme.RADIUS, UiTheme.HEADER_TOP);
        draw.vertical(panelX, panelY + UiTheme.RADIUS, panelW, UiTheme.HEADER_H - UiTheme.RADIUS,
                UiTheme.HEADER_TOP, UiTheme.HEADER);
        draw.rect(panelX, panelY + UiTheme.HEADER_H - 0.5f, panelW, 0.5f, UiTheme.DIVIDER);
        draw.textMid(title.getString(), panelX + 16.0f, panelY + UiTheme.HEADER_H * 0.5f,
                UiTheme.logo(), UiTheme.LOGO);
        draw.textRightMid(module.worldFreeLayout.getValue() ? "Free layout" : "Snap to slots", panelX + panelW - 16.0f,
                panelY + UiTheme.HEADER_H * 0.5f, UiTheme.small(), UiTheme.LABEL);

        if (panelH >= 260.0f) {
            draw.textCenter("Drag the TargetHUD beside the player", width * 0.5f,
                    panelY + UiTheme.HEADER_H + 18.0f, UiTheme.small(), UiTheme.LABEL);
        }
        if (minecraft == null || minecraft.player == null) {
            draw.textCenter("Join a world to preview", width * 0.5f,
                    entity.y() + entity.height() * 0.5f,
                    UiTheme.label(), UiTheme.LABEL);
        }

        draw.outline(entity.x() - 2.0f, entity.y() - 2.0f, entity.width() + 4.0f,
                entity.height() + 4.0f, UiTheme.GROUP_RADIUS, 0.5f, UiTheme.SIDE_TEXT);
        float footerY = panelY + panelH - FOOTER_H;
        draw.rect(panelX, footerY, panelW, FOOTER_H, UiTheme.RADIUS, UiTheme.FOOTER);
        draw.rect(panelX, footerY, panelW, UiTheme.RADIUS, UiTheme.FOOTER);
        draw.rect(panelX, footerY, panelW, 0.5f, UiTheme.DIVIDER);
        draw.textMid(String.format(java.util.Locale.ROOT, "X %.2f   Y %.2f",
                        module.worldOffsetX.getValue().doubleValue(), module.worldOffsetY.getValue().doubleValue()),
                panelX + 16.0f, footerY + FOOTER_H * 0.5f, UiTheme.small(), UiTheme.LABEL);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        if (button == 0 && visualCardContains(x, y)) {
            dragging = true;
            dragOffsetX = (float) x - (card.x() + card.width() * 0.5f);
            dragOffsetY = (float) y - (card.y() + card.height() * 0.5f);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!dragging) return super.mouseDragged(x, y, button, dx, dy);
        float centerX = (float) x - dragOffsetX;
        float centerY = (float) y - dragOffsetY;
        float cardX = centerX - cardWidth * 0.5f;
        float cardY = centerY - cardHeight * 0.5f;
        if (module.worldFreeLayout.getValue()) {
            cardX = centerX - cardWidth * 0.5f;
            module.worldOffsetX.setValue((cardX - defaultCardX) / entityHeight);
            module.worldOffsetY.setValue((cardY - defaultCardY) / entityHeight);
        } else {
            snapToZone(zoneAt(centerX, centerY));
        }
        updateCardBounds();
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (dragging) {
            dragging = false;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    private boolean visualCardContains(double x, double y) {
        return card.contains(x, y);
    }

    @Override
    public void removed() {
        dragging = false;
        if (Sin30Client.instance != null) Sin30Client.instance.getConfigManager().saveAll();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
