package client.sin30.render.esp;

import client.sin30.ClientBase;
import client.sin30.Sin30Client;
import client.sin30.event.impl.RenderEvent;
import client.sin30.event.impl.WorldOverlay2DEvent;
import client.sin30.modules.impl.render.GlowESP;
import client.sin30.render.*;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.scores.PlayerTeam;
import org.joml.Matrix4f;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class GlowEspRenderer extends ClientBase implements AutoCloseable {
    private record Projected(Player player, EspLayout.Bounds bounds) { }
    private record OutlineTarget(Entity entity, EspLayout.Bounds bounds) { }
    private record Text(String value, int color, FontRenderer font) { }
    private final GlowESP module;
    private final List<Projected> projected = new ArrayList<>();
    private final List<OutlineTarget> outlineTargets = new ArrayList<>();
    private final EntityGlowCapture glowCapture = new EntityGlowCapture();
    private final GlowBloomShader bloomShader = new GlowBloomShader();

    public GlowEspRenderer(GlowESP module) { this.module = module; }

    public void renderWorld(RenderEvent event) {
        projected.clear();
        outlineTargets.clear();
        if (mc.level == null || mc.player == null) return;
        var camera = mc.gameRenderer.getMainCamera();
        var cameraPos = camera.getPosition();
        Matrix4f matrix = new Matrix4f(event.projection()).mul(event.poseStack().last().pose());
        int width = mc.getWindow().getGuiScaledWidth(), height = mc.getWindow().getGuiScaledHeight();
        List<Entity> selected = new ArrayList<>();
        for (var entity : mc.level.entitiesForRendering()) {
            double x = Mth.lerp(event.partialTick(), entity.xOld, entity.getX());
            double y = Mth.lerp(event.partialTick(), entity.yOld, entity.getY());
            double z = Mth.lerp(event.partialTick(), entity.zOld, entity.getZ());
            var box = entity.getBoundingBox().move(x - entity.getX(), y - entity.getY(), z - entity.getZ());
            var screen = EspProjection.project(box, cameraPos, matrix, width, height);
            if (screen == null) continue;
            if (entity instanceof LivingEntity living) {
                if (living instanceof Player player && module.playerInfoTarget(player)) projected.add(new Projected(player, screen));
                if (module.glowTarget(living)) {
                    selected.add(living);
                    if (module.mode.is("Outlined 2D")) outlineTargets.add(new OutlineTarget(living, screen));
                }
            } else if (entity instanceof ItemEntity item && module.glowItem(item)) {
                selected.add(item);
                if (module.mode.is("Outlined 2D")) outlineTargets.add(new OutlineTarget(item, screen));
            }
        }
        projected.sort(Comparator.comparingDouble((Projected p) -> mc.player.distanceToSqr(p.player)).reversed());
        if (!selected.isEmpty() && module.mode.is("Glow")) {
            try {
                this.glowCapture.capture(event.poseStack(), event.partialTick(), selected, entity -> true,
                        entity -> entity instanceof LivingEntity living
                                ? new java.awt.Color(module.targetColor(living), true)
                                : new java.awt.Color(module.itemColor((ItemEntity) entity), true));
                if (this.glowCapture.isReady()) {
                    this.bloomShader.render(this.glowCapture.getTextureId(), this.glowCapture.getWidth(),
                            this.glowCapture.getHeight(), module.bloomRadius.getValue().floatValue(),
                            module.bloomCompression.getValue().floatValue());
                }
            } catch (RuntimeException error) {
                logger.error("GlowESP Sin30 glow render failed; disabling module", error);
                module.setEnabled(false);
            }
        }
    }

    public void renderOverlay(WorldOverlay2DEvent event) {
        if (mc.options.hideGui || (projected.isEmpty() && outlineTargets.isEmpty())) return;
        GuiGraphics graphics = event.guiGraphics();
        graphics.flush();
        Renderer.render(graphics, canvas -> {
            if (module.mode.is("Outlined 2D")) {
                for (OutlineTarget target : outlineTargets) {
                    int color = target.entity instanceof LivingEntity living
                            ? module.targetColor(living) : module.itemColor((ItemEntity) target.entity);
                    try (Paint paint = new Paint().setColor(color).setStrokeCap(Paint.StrokeCap.STROKE)
                            .setStrokeWidth(1.0f)) {
                        canvas.drawRect(Rectangle.ofXYWH(target.bounds.x(), target.bounds.y(),
                                target.bounds.width(), target.bounds.height()), paint);
                    }
                }
            }
            for (Projected target : projected) {
                if (module.playerInfoTarget(target.player)) drawPlayerInfo(graphics, canvas, module, target.player, target.bounds, false);
            }
        });
    }

    /** Returns the same hit rectangles that the editor drags. No separate preview layout. */
    public static List<EspLayout.Widget> drawPlayerInfo(GuiGraphics graphics, DrawContext canvas, GlowESP module,
                                                       Player player, EspLayout.Bounds entity, boolean editing) {
        List<Text> parts = nameParts(module, player);
        List<ItemStack> equipment = equipment(module, player, editing);
        float unit = EspLayout.unit(entity.height(), module.scale.getValue().floatValue());
        float nameWidth = 8;
        for (Text part : parts) nameWidth += part.font.getWidth(part.value) + 4;
        float nameHeight = 18 * unit;
        var widgets = EspLayout.arrange(module, entity, nameWidth * unit, nameHeight, equipment.size(), unit);
        for (var widget : widgets) {
            if (widget.equipment()) drawEquipment(graphics, canvas, module, equipment, widget, unit, module.peeking());
            else drawName(canvas, module, parts, widget.bounds(), unit);
        }
        return widgets;
    }

    private static void drawName(DrawContext canvas, GlowESP module, List<Text> parts, EspLayout.Bounds box, float unit) {
        RenderSystem.disableDepthTest();
        canvas.drawRoundedRect(RoundedRectangle.ofXYWHR(box.x(), box.y(), box.width(), box.height(), 4 * unit),
                new Paint().setColor(module.background.getValue()));
        canvas.save();
        try {
            canvas.translate(box.x(), box.y()); canvas.scale(unit, unit);
            float x = 4;
            for (Text part : parts) {
                canvas.drawString(part.value, x, 2, part.font, new Paint().setColor(part.color));
                x += part.font.getWidth(part.value) + 4;
            }
        } finally { canvas.restore(); }
    }

    private static void drawEquipment(GuiGraphics graphics, DrawContext canvas, GlowESP module, List<ItemStack> stacks,
                                      EspLayout.Widget widget, float unit, boolean peek) {
        var box = widget.bounds();
        RenderSystem.disableDepthTest();
        canvas.drawRoundedRect(RoundedRectangle.ofXYWHR(box.x(), box.y(), box.width(), box.height(), 4 * unit),
                new Paint().setColor(module.background.getValue()));
        for (int i = 0; i < stacks.size(); i++) {
            float x = box.x() + (widget.vertical() ? 3 : i * 22 + 3) * unit;
            float y = box.y() + (widget.vertical() ? i * 22 + 3 : 3) * unit;
            ItemStack stack = stacks.get(i);
            if (stack.isEmpty()) {
                canvas.drawRectXYWH(x + 6 * unit, y + 7 * unit, 4 * unit, unit, new Paint().setColor(0x80808080));
            } else {
                graphics.pose().pushPose();
                try {
                    graphics.pose().translate(x, y, 0); graphics.pose().scale(unit, unit, 1);
                    graphics.renderItem(stack, 0, 0);
                    graphics.renderItemDecorations(mc.font, stack, 0, 0);
                    graphics.flush();
                } finally { graphics.pose().popPose(); }
                RenderSystem.disableDepthTest();
                if (peek) drawEnchantments(canvas, module, stack, x, y, unit, widget.vertical());
            }
        }
    }

    private static void drawEnchantments(DrawContext canvas, GlowESP module, ItemStack stack, float x, float y, float unit, boolean vertical) {
        List<String> names = EnchantmentHelper.getEnchantments(stack).entrySet().stream()
                .map(entry -> abbreviation(clean(entry.getKey().getFullname(1).getString()).replaceAll("\\s+[IVXLCDM]+$", "")) + entry.getValue())
                .sorted().toList();
        if (names.isEmpty()) return;
        FontRenderer font = FontPresets.googleSans(10);
        float max = (float)names.stream().mapToDouble(font::getWidth).max().orElse(0);
        float px = vertical ? x + 21 * unit : x + (16 - max) * unit / 2;
        float py = vertical ? y + (16 - names.size() * 12) * unit / 2 : y - (names.size() * 12 + 5) * unit;
        canvas.drawRoundedRect(RoundedRectangle.ofXYWHR(px - 3 * unit, py - 2 * unit, (max + 6) * unit,
                (names.size() * 12 + 4) * unit, 3 * unit), new Paint().setColor(module.background.getValue()));
        canvas.save();
        try {
            canvas.translate(px, py); canvas.scale(unit, unit);
            for (int i = 0; i < names.size(); i++) canvas.drawString(names.get(i), 0, i * 12, font, new Paint().setColor(module.textColor.getValue()));
        } finally { canvas.restore(); }
    }

    private static List<Text> nameParts(GlowESP module, Player player) {
        var main = FontPresets.googleSans(12); var small = FontPresets.googleSans(10);
        List<Text> parts = new ArrayList<>();
        if (module.nameDetails.isSelected("Server rank")) {
            String rank = "";
            if (player.getTeam() instanceof PlayerTeam team) rank = clean(team.getPlayerPrefix().getString()).trim();
            var connection = mc.getConnection();
            var info = connection == null ? null : connection.getPlayerInfo(player.getUUID());
            if (rank.isEmpty() && info != null && info.getTabListDisplayName() != null) {
                String tab = clean(info.getTabListDisplayName().getString()), name = player.getName().getString();
                int at = tab.indexOf(name); if (at > 0) rank = tab.substring(0, at).trim();
            }
            if (!rank.isEmpty()) parts.add(new Text(rank, module.textColor.getValue(), small));
        }
        parts.add(new Text(clean(player.getName().getString()), module.textColor.getValue(), main));
        float health = Sin30Client.getInstance() == null ? player.getHealth()
                : Sin30Client.getInstance().getPlayerHealthTracker().health(player);
        if (module.nameDetails.isSelected("Health")) parts.add(new Text(Math.round(health + player.getAbsorptionAmount()) + "hp",
                healthColor(health / Math.max(1, player.getMaxHealth())), small));
        if (module.nameDetails.isSelected("Ping")) {
            var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(player.getUUID());
            if (info != null) parts.add(new Text(Math.max(0, info.getLatency()) + "ms", module.textColor.getValue(), small));
        }
        return parts;
    }

    public static List<ItemStack> equipment(GlowESP module, Player player, boolean placeholders) {
        List<ItemStack> stacks = new ArrayList<>();
        String[] names = {"Helmet", "Chestplate", "Leggings", "Boots", "Main hand"};
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND};
        for (int i = 0; i < names.length; i++) {
            ItemStack stack = player.getItemBySlot(slots[i]);
            if (module.slots.isSelected(names[i]) && (placeholders || !stack.isEmpty())) stacks.add(stack);
        }
        return stacks;
    }
    public static String abbreviation(String name) {
        String[] words = name.trim().split("\\s+");
        if (words.length == 1) return words[0].substring(0, Math.min(3, words[0].length()));
        StringBuilder result = new StringBuilder();
        for (String word : words) if (!word.isEmpty()) result.append(word.charAt(0));
        return result.toString();
    }
    private static String clean(String value) { String result = ChatFormatting.stripFormatting(value); return result == null ? "" : result; }
    public static int healthColor(float health) {
        float t = Math.max(0, Math.min(1, health));
        int a = t < .5f ? -38302 : -15253, b = t < .5f ? -15253 : -6560885;
        float mix = t < .5f ? t * 2 : (t - .5f) * 2;
        int result = 0xFF000000;
        for (int shift : new int[]{0, 8, 16}) result |= Math.round(((a >> shift) & 255) * (1 - mix) + ((b >> shift) & 255) * mix) << shift;
        return result;
    }
    @Override public void close() {
        glowCapture.close();
        bloomShader.close();
        projected.clear();
        outlineTargets.clear();
    }
}
