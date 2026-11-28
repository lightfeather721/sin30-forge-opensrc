package client.sin30.modules.impl.render;

import client.sin30.Sin30Client;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.RenderEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.event.impl.WorldOverlay2DEvent;
import client.sin30.gui.click.EspLayoutScreen;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.render.esp.GlowEspRenderer;
import client.sin30.render.esp.EntityCullingCompat;
import client.sin30.settings.impl.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** Sin30 GlowESP and the complete player-information ESP in one module. */
public final class GlowESP extends Module {
    /** Glow groups. Items is kept at the end so existing persisted target ordinals remain stable. */
    public enum Target { SELF, ENEMY, TEAM, MOBS, ITEMS }

    public static final class TargetSettings extends GroupSetting {
        public final BooleanSetting enabled;
        public final ColorSetting color;
        TargetSettings(String name, boolean enabled, int color) {
            this(name, new BooleanSetting("Enabled", enabled), new ColorSetting("Color", color));
        }
        private TargetSettings(String name, BooleanSetting enabled, ColorSetting color) {
            super(name, enabled, color); this.enabled = enabled; this.color = color;
        }
    }

    private final TargetSettings[] targetSettings = {
            new TargetSettings("Self", false, -2562832), new TargetSettings("Enemy", true, -8857601),
            new TargetSettings("Team", false, -8585312), new TargetSettings("Mobs", false, -3105793),
            new TargetSettings("Items", false, 0xFF55FFFF)};
    public final GroupSetting targets = new GroupSetting("Targets", targetSettings);
    /** Sin30 uses a bloom pass for model glow and a separate screen-space outline mode. */
    public final ModeSetting mode = new ModeSetting("Mode", "Glow", "Outlined 2D").withDefault("Glow");
    public final NumberSetting bloomRadius = new NumberSetting("Bloom Radius", 14, 1, 30, 1,
            () -> mode.is("Glow"));
    public final NumberSetting bloomCompression = new NumberSetting("Bloom Compression", 2, 1, 10, .1,
            () -> mode.is("Glow"));
    public final ActionSetting editLayout = new ActionSetting("Edit layout", () -> mc.setScreen(new EspLayoutScreen(mc.screen, this)));
    public final BooleanSetting names = new BooleanSetting("Names", true);
    public final MultiSelectSetting nameDetails = new MultiSelectSetting("Name details", "Health", "Server rank", "Ping")
            .withVisibility(names::getValue);
    public final BooleanSetting equipment = new BooleanSetting("Equipment", true);
    public final MultiSelectSetting slots = new MultiSelectSetting("Slots", "Helmet", "Chestplate", "Leggings", "Boots", "Main hand")
            .withDefaults("Helmet", "Chestplate", "Leggings", "Boots", "Main hand").withVisibility(equipment::getValue);
    public final BooleanSetting enchantPeek = new BooleanSetting("Enchant peek", true, equipment::getValue);
    // Sin30's LWJGL2 key 56 is GLFW Left Alt (342), not GLFW key 56.
    public final KeybindSetting peekKey = new KeybindSetting("Peek key", GLFW.GLFW_KEY_LEFT_ALT);
    public final NumberSetting distance = new NumberSetting("Distance", 256, 8, 256, 8);
    public final NumberSetting scale = new NumberSetting("Scale", 1, .5, 2, .05);
    public final ColorSetting textColor = new ColorSetting("Text color", 0xFFFFFFFF);
    public final ColorSetting background = new ColorSetting("Background", -1609033185);
    public final NumberSetting nameZone = new NumberSetting("Name zone", 0, 0, 3, 1, () -> false);
    public final NumberSetting equipmentZone = new NumberSetting("Equipment zone", 3, 0, 3, 1, () -> false);
    public final BooleanSetting freeLayout = new BooleanSetting("Free layout", false, () -> false);
    public final BooleanSetting equipmentFirst = new BooleanSetting("Equipment first", false, () -> false);
    public final NumberSetting nameFreeX = new NumberSetting("Name free X", 0, -2, 2, .0001, () -> false);
    public final NumberSetting nameFreeY = new NumberSetting("Name free Y", -.72, -2, 2, .0001, () -> false);
    public final NumberSetting equipmentFreeX = new NumberSetting("Equipment free X", -.6, -2, 2, .0001, () -> false);
    public final NumberSetting equipmentFreeY = new NumberSetting("Equipment free Y", 0, -2, 2, .0001, () -> false);
    private final GlowEspRenderer renderer = new GlowEspRenderer(this);

    public GlowESP() {
        super("GlowESP", Category.RENDER);
        peekKey.setVisibility(() -> equipment.getValue() && enchantPeek.getValue());
    }

    public TargetSettings target(Target target) {
        return targetSettings[target.ordinal()];
    }
    public Target classify(LivingEntity entity) {
        if (mc.player == null || !entity.isAlive() || entity instanceof ArmorStand) return null;
        if (entity instanceof Player player && player.isSpectator()) return null;
        if (FreeCam.isBodyEntity(entity)) return Target.SELF;
        if (entity == mc.player) return mc.options.getCameraType().isFirstPerson() ? null : Target.SELF;
        if (entity instanceof Player player) return sameTeam(mc.player, player) ? Target.TEAM : Target.ENEMY;
        return Target.MOBS;
    }
    public boolean glowTarget(LivingEntity entity) {
        Target type = classify(entity);
        return isEnabled() && type != null && target(type).enabled.getValue();
    }
    /** Returns whether a dropped ItemEntity belongs to the new Items glow group. */
    public boolean glowItem(ItemEntity entity) {
        return isEnabled() && entity != null && !entity.isRemoved()
                && !entity.getItem().isEmpty() && target(Target.ITEMS).enabled.getValue()
                && mc.player != null
                && mc.player.distanceToSqr(entity) <= Math.pow(distance.getValue().doubleValue(), 2);
    }
    public int targetColor(LivingEntity entity) {
        Target type = classify(entity);
        return target(type == null ? Target.ENEMY : type).color.getValue();
    }
    public int itemColor(ItemEntity entity) {
        return target(Target.ITEMS).color.getValue();
    }
    public boolean playerInfoTarget(Player player) {
        return isEnabled() && classify(player) != null && mc.player.distanceToSqr(player) <= Math.pow(distance.getValue().doubleValue(), 2);
    }
    private static boolean sameTeam(Player local, Player other) {
        if (local.isAlliedTo(other)) return true;
        var localColor = local.getDisplayName().getStyle().getColor();
        if (localColor != null && localColor.equals(other.getDisplayName().getStyle().getColor())) return true;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack a = local.getItemBySlot(slot), b = other.getItemBySlot(slot);
            if (a.getItem() instanceof DyeableLeatherItem leatherA && b.getItem() instanceof DyeableLeatherItem leatherB
                    && leatherA.hasCustomColor(a) && leatherB.hasCustomColor(b) && leatherA.getColor(a) == leatherB.getColor(b)) return true;
        }
        return false;
    }
    public boolean peeking() {
        int key = peekKey.getValue();
        return equipment.getValue() && enchantPeek.getValue() && key > 0
                && GLFW.glfwGetKey(mc.getWindow().getWindow(), key) == GLFW.GLFW_PRESS;
    }
    public void resetLayout() {
        nameZone.setValue(0); equipmentZone.setValue(3); freeLayout.setValue(false); equipmentFirst.setValue(false);
        nameFreeX.setValue(0); nameFreeY.setValue(-.72); equipmentFreeX.setValue(-.6); equipmentFreeY.setValue(0);
    }
    public void resetRenderer() { renderer.close(); }
    @Override protected void onDisable() { resetRenderer(); }
    /** TickEvent runs at Minecraft.tick HEAD, before EntityCulling can skip entity animation. */
    @EventTarget public void keepTargetAnimations(TickEvent event) {
        if (mc.level == null || mc.player == null) return;
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity living && (glowTarget(living)
                    || ((names.getValue() || equipment.getValue()) && living instanceof Player player && playerInfoTarget(player)))) {
                EntityCullingCompat.keepTicking(living);
            }
        }
    }
    @EventTarget public void renderWorld(RenderEvent event) { renderer.renderWorld(event); }
    @EventTarget public void renderOverlay(WorldOverlay2DEvent event) { renderer.renderOverlay(event); }

    public static GlowESP active() {
        return Sin30Client.instance == null ? null : Sin30Client.instance.getModuleManager().getModule(GlowESP.class);
    }
}
