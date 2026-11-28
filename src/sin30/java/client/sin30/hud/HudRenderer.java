package client.sin30.hud;

import client.sin30.Sin30Client;
import client.sin30.gui.click.HudEditorScreen;
import client.sin30.gui.click.NotificationCards;
import client.sin30.manager.NotificationManager;
import client.sin30.modules.impl.render.Hud;
import client.sin30.gui.click.ModuleStatusPanel;
import client.sin30.gui.click.ScoreboardCard;
import client.sin30.gui.click.PlaytimeCard;
import client.sin30.gui.click.HotkeysCard;
import client.sin30.gui.click.PotionEffectsCard;
import client.sin30.modules.impl.render.ScoreBoard;
import client.sin30.modules.impl.render.TargetHUD;
import client.sin30.sin30.WatermarkRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import java.util.ArrayList;
import java.util.List;

/** The same widget bounds and renderers drive both gameplay and HUD editing. */
public final class HudRenderer {
    public record Widget(HudLayout.Type type, HudLayout.Size size, HudLayout.Bounds bounds,
                         List<NotificationManager.Card> cards) { }
    private HudRenderer() { }

    public static List<NotificationManager.Card> notices(boolean preview) {
        if (preview) return NotificationCards.preview();
        return Sin30Client.instance == null ? List.of() : Sin30Client.instance.getNotificationManager().cards();
    }
    public static HudLayout.Size size(HudLayout.Type type, List<NotificationManager.Card> cards, int screenW, float scale) {
        if (type == HudLayout.Type.WATERMARK) return new HudLayout.Size(WatermarkRenderer.guiWidth(), WatermarkRenderer.guiHeight());
        if (type == HudLayout.Type.ICON_WATERMARK) return new HudLayout.Size(IconWatermarkRenderer.SIZE, IconWatermarkRenderer.SIZE);
        if (type == HudLayout.Type.SCOREBOARD) return ScoreboardCard.size();
        if (type == HudLayout.Type.PLAYTIME) return PlaytimeCard.size();
        if (type == HudLayout.Type.SCAFFOLD_COUNTER) return ModuleStatusPanel.size();
        if (type == HudLayout.Type.HOTKEYS) return HotkeysCard.size();
        if (type == HudLayout.Type.TARGET_HUD) return client.sin30.gui.click.TargetHudCard.size();
        if (type == HudLayout.Type.MAP) return client.sin30.gui.click.MapHudCard.size();
        if (type == HudLayout.Type.POTION_EFFECTS) return PotionEffectsCard.size();
        return NotificationCards.size();
    }
    public static List<Widget> arrange(HudLayout layout, List<NotificationManager.Card> cards, int screenW, int screenH) {
        return arrange(layout, cards, screenW, screenH, false);
    }
    public static List<Widget> arrange(HudLayout layout, List<NotificationManager.Card> cards, int screenW, int screenH, boolean preview) {
        List<Widget> widgets = new ArrayList<>();
        if (!preview && layout.entry(HudLayout.Type.SCAFFOLD_COUNTER).visible()) ModuleStatusPanel.prepare();
        if (!preview && layout.entry(HudLayout.Type.HOTKEYS).visible()) HotkeysCard.prepare();
        if (!preview && layout.entry(HudLayout.Type.POTION_EFFECTS).visible()) PotionEffectsCard.prepare();
        for (HudLayout.Type type : HudLayout.Type.values()) {
            if (!layout.entry(type).visible()) continue;
            if (type == HudLayout.Type.POTION_EFFECTS && !preview && !PotionEffectsCard.visible()) continue;
            if (type == HudLayout.Type.SCOREBOARD && !preview && !ScoreBoard.visible()) continue;
            if (type == HudLayout.Type.TARGET_HUD && !preview
                    && (TargetHUD.active() == null || !TargetHUD.active().isEnabled()
                    || TargetHUD.active().currentTarget() == null)) continue;
            HudLayout.Size size = !preview && type == HudLayout.Type.SCAFFOLD_COUNTER
                    ? ModuleStatusPanel.liveSize()
                    : !preview && type == HudLayout.Type.HOTKEYS
                    ? HotkeysCard.liveSize()
                    : !preview && type == HudLayout.Type.POTION_EFFECTS
                    ? PotionEffectsCard.liveSize()
                    : size(type, cards, screenW, layout.entry(type).scale());
            var bounds = layout.bounds(type, size, screenW, screenH);
            widgets.add(new Widget(type, size, bounds, cards));
        }
        return widgets;
    }
    public static void render(GuiGraphics graphics) {
        Hud module = Hud.active();
        Minecraft minecraft = Minecraft.getInstance();
        if (module == null || !module.isEnabled() || minecraft.screen instanceof HudEditorScreen) {
            ModuleStatusPanel.resetAnimation();
            HotkeysCard.resetAnimation();
            PotionEffectsCard.reset();
            return;
        }
        if (!module.layout().entry(HudLayout.Type.SCAFFOLD_COUNTER).visible()) ModuleStatusPanel.resetAnimation();
        if (!module.layout().entry(HudLayout.Type.HOTKEYS).visible()) HotkeysCard.resetAnimation();
        if (!module.layout().entry(HudLayout.Type.POTION_EFFECTS).visible()) PotionEffectsCard.reset();
        HudRenderPass.begin();
        try {
            for (Widget widget : arrange(module.layout(), notices(false), graphics.guiWidth(), graphics.guiHeight())) draw(graphics, widget);
        } finally {
            HudRenderPass.end();
        }
    }
    public static void draw(GuiGraphics graphics, Widget widget) {
        var bounds = widget.bounds;
        if (widget.type == HudLayout.Type.WATERMARK) {
            WatermarkRenderer.render(graphics, bounds.x(), bounds.y(), bounds.scale());
            return;
        }
        if (widget.type == HudLayout.Type.ICON_WATERMARK) {
            IconWatermarkRenderer.render(graphics, bounds.x(), bounds.y(), bounds.scale()); return;
        }
        if (widget.type == HudLayout.Type.SCAFFOLD_COUNTER) {
            ModuleStatusPanel.render(graphics, widget); return;
        }
        if (widget.type == HudLayout.Type.SCOREBOARD) { ScoreboardCard.render(graphics, widget); return; }
        if (widget.type == HudLayout.Type.PLAYTIME) { PlaytimeCard.render(graphics, widget); return; }
        if (widget.type == HudLayout.Type.HOTKEYS) { HotkeysCard.render(graphics, widget); return; }
        if (widget.type == HudLayout.Type.POTION_EFFECTS) { PotionEffectsCard.render(graphics, widget); return; }
        if (widget.type == HudLayout.Type.TARGET_HUD) { client.sin30.gui.click.TargetHudCard.render(graphics, widget); return; }
        if (widget.type == HudLayout.Type.MAP) { client.sin30.gui.click.MapHudCard.render(graphics, widget); return; }
        NotificationCards.render(graphics, widget);
    }
}
