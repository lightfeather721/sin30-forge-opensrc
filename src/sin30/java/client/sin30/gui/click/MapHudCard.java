package client.sin30.gui.click;

import client.sin30.gui.click.UiDraw.Scope;
import client.sin30.modules.impl.combat.AntiBots;
import client.sin30.modules.impl.world.Teams;
import client.sin30.hud.HudLayout;
import client.sin30.hud.HudRenderer;
import client.sin30.modules.impl.render.Hud;
import client.sin30.render.Renderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Compact top-down radar showing nearby enemy entities around the local player. */
public final class MapHudCard {
    public static final float WIDTH = 160.0f;
    public static final float HEIGHT = 160.0f;
    private static final float RADAR_SIZE = 144.0f;
    private static final float RADAR_X = (WIDTH - RADAR_SIZE) * 0.5f;
    private static final float RADAR_Y = (HEIGHT - RADAR_SIZE) * 0.5f;
    private static final float RADAR_RADIUS = RADAR_SIZE * 0.5f;
    private static final float RANGE = 32.0f;
    private static final float VIEW_HALF_ANGLE = 32.0f;

    private record Enemy(float right, float forward, float distance, boolean focused, boolean teammate) { }

    private MapHudCard() { }

    public static HudLayout.Size size() { return new HudLayout.Size(WIDTH, HEIGHT); }

    public static void render(GuiGraphics graphics, HudRenderer.Widget widget) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.player == null || minecraft.level == null) return;
        Renderer.render(graphics, canvas -> {
            CanvasUiDraw draw = new CanvasUiDraw();
            draw.begin(canvas, graphics, false);
            draw.preparePanels();
            draw(draw, widget, liveEnemies(), minecraft.player.getYRot());
        });
    }

    static void drawPreview(UiDraw draw, HudRenderer.Widget widget) {
        draw(draw, widget, previewEnemies(), 180.0f);
    }

    static void draw(UiDraw draw, HudRenderer.Widget widget, List<Enemy> enemies, float headingDegrees) {
        HudLayout.Bounds bounds = widget.bounds();
        try (Scope scope = draw.push()) {
            draw.translate(bounds.x(), bounds.y());
            draw.scale(bounds.scale());
            draw.shadow(0.0f, 0.0f, WIDTH, HEIGHT, UiTheme.RADIUS, 12.0f, UiTheme.SHADOW);
            draw.panel(0.0f, 0.0f, WIDTH, HEIGHT, UiTheme.RADIUS, UiTheme.WINDOW, 1.0f);
            draw.outline(0.5f, 0.5f, WIDTH - 1.0f, HEIGHT - 1.0f,
                    UiTheme.RADIUS, 0.5f, UiTheme.alpha(UiTheme.GROUP_BORDER, 0.7f));

            draw.rect(RADAR_X, RADAR_Y, RADAR_SIZE, RADAR_SIZE, RADAR_RADIUS,
                    UiTheme.alpha(UiTheme.GROUP, 0.76f));
            draw.outline(RADAR_X, RADAR_Y, RADAR_SIZE, RADAR_SIZE, RADAR_RADIUS, 0.7f,
                    UiTheme.alpha(UiTheme.GROUP_BORDER, 0.82f));

                float centerX = RADAR_X + RADAR_RADIUS;
                float centerY = RADAR_Y + RADAR_RADIUS;
                draw.outline(centerX - 48.0f, centerY - 48.0f, 96.0f, 96.0f, 48.0f, 0.45f,
                        UiTheme.alpha(UiTheme.GROUP_BORDER, 0.36f));
                draw.outline(centerX - 24.0f, centerY - 24.0f, 48.0f, 48.0f, 24.0f, 0.45f,
                        UiTheme.alpha(UiTheme.GROUP_BORDER, 0.3f));
                draw.rect(centerX - 0.5f, RADAR_Y + 10.0f, 1.0f, RADAR_SIZE - 20.0f, 0.5f,
                        UiTheme.alpha(UiTheme.GROUP_BORDER, 0.32f));
                draw.rect(RADAR_X + 10.0f, centerY - 0.5f, RADAR_SIZE - 20.0f, 1.0f, 0.5f,
                        UiTheme.alpha(UiTheme.GROUP_BORDER, 0.32f));
                drawNorthMarker(draw, centerX, centerY, headingDegrees);
                drawFov(draw, centerX, centerY);

            for (Enemy enemy : enemies) {
                    float dotX = centerX + enemy.right() * RADAR_RADIUS;
                    float dotY = centerY - enemy.forward() * RADAR_RADIUS;
                    float dotSize = enemy.focused() ? 8.0f : 6.0f;
                    int color = enemy.teammate() ? UiTheme.TEAM : enemy.focused() ? UiTheme.ORANGE : UiTheme.ACCENT;
                    draw.shadow(dotX - dotSize * 0.5f, dotY - dotSize * 0.5f,
                            dotSize, dotSize, dotSize * 0.5f, 5.0f, UiTheme.alpha(color, 0.65f));
                    draw.rect(dotX - dotSize * 0.5f, dotY - dotSize * 0.5f,
                            dotSize, dotSize, dotSize * 0.5f, color);
                    if (enemy.focused()) {
                        draw.textMid(String.format(Locale.ROOT, "%.1fm", enemy.distance()),
                                dotX + 7.0f, dotY, UiTheme.small(), UiTheme.LABEL);
                    }
            }

            // Concave layered arrow: the side notches keep the direction readable at radar scale.
            draw.concaveArrow(centerX, centerY, 15.0f, 19.0f, UiTheme.TITLE);
            draw.concaveArrow(centerX, centerY + 0.4f, 8.5f, 11.5f, UiTheme.ACCENT);
        }
    }

    /** Places north on the radar relative to the local player's current heading. */
    private static void drawNorthMarker(UiDraw draw, float centerX, float centerY, float headingDegrees) {
        float yaw = (float) Math.toRadians(headingDegrees);
        float radius = RADAR_RADIUS - 9.0f;
        // Minecraft's positive screen-right direction is the camera's local
        // right vector (-cos(yaw), -sin(yaw)).  The previous sign placed
        // north and every entity mirrored horizontally around the player.
        float right = (float) Math.sin(yaw);
        float forward = -((float) Math.cos(yaw));
        draw.textCenter("N", centerX + right * radius, centerY - forward * radius,
                UiTheme.small(), UiTheme.MUTED);
    }

    /** Draws the local player's horizontal view cone, pointing toward radar north. */
    private static void drawFov(UiDraw draw, float centerX, float centerY) {
        int color = UiTheme.alpha(UiTheme.ACCENT, 0.14f);
        float radius = RADAR_RADIUS - 2.0f;
        draw.sector(centerX, centerY, radius, -90.0f - VIEW_HALF_ANGLE,
                -90.0f + VIEW_HALF_ANGLE, color);
    }

    private static List<Enemy> previewEnemies() {
        return List.of(
                new Enemy(-0.45f, 0.28f, 12.6f, true, false),
                new Enemy(0.22f, 0.62f, 21.3f, false, false),
                new Enemy(0.64f, -0.34f, 26.8f, false, false),
                new Enemy(-0.72f, -0.52f, 29.4f, false, true));
    }

    private static List<Enemy> liveEnemies() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.player == null || minecraft.level == null) return List.of();
        List<Enemy> result = new ArrayList<>();
        float yaw = (float) Math.toRadians(minecraft.player.getYRot());
        float sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw);
        for (var entity : minecraft.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !isEnemy(minecraft, living)) continue;
            double dx = living.getX() - minecraft.player.getX();
            double dz = living.getZ() - minecraft.player.getZ();
            float distance = (float) Math.hypot(dx, dz);
            if (distance > RANGE || distance < 0.01f) continue;
            // A player facing south (yaw 0) sees west on the right side of
            // the screen, so the horizontal component is the negated world
            // X/Z dot product.  Keep forward unchanged.
            float right = radarRight(dx, dz, sin, cos);
            float forward = radarForward(dx, dz, sin, cos);
            boolean teammate = living instanceof Player player && sameTeam(minecraft, player);
            result.add(new Enemy(right, forward, distance,
                    living == client.sin30.modules.impl.combat.KillAura.target, teammate));
        }
        return result;
    }

    /** Converts a world-space offset to radar right, preserving Minecraft's camera handedness. */
    static float radarRight(double dx, double dz, float sinYaw, float cosYaw) {
        return (float) (-(dx * cosYaw + dz * sinYaw) / RANGE);
    }

    /** Converts a world-space offset to radar forward; positive values are drawn toward the top. */
    static float radarForward(double dx, double dz, float sinYaw, float cosYaw) {
        return (float) ((dz * cosYaw - dx * sinYaw) / RANGE);
    }

    private static boolean isEnemy(Minecraft minecraft, LivingEntity entity) {
        if (!entity.isAlive() || entity == minecraft.player) return false;
        Hud hud = Hud.active();
        java.util.function.Predicate<String> selected = target -> hud == null
                ? target.equals("Players") || target.equals("Monsters")
                : hud.mapTargets.isSelected(target);
        if (entity instanceof Player player) {
            if (player.isSpectator() || player.isSleeping()) return false;
            if (AntiBots.INSTANCE != null && AntiBots.INSTANCE.isEnabled()
                    && (AntiBots.isBot(entity) || AntiBots.isBedWarsBot(entity))) return false;
            return sameTeam(minecraft, player) ? selected.test("Teammates") : selected.test("Players");
        }
        if (entity instanceof Monster) return selected.test("Monsters");
        if (entity instanceof Slime) return selected.test("Slimes");
        return entity instanceof Animal || entity instanceof Squid || entity instanceof Villager
                ? selected.test("Animals") : false;
    }

    private static boolean sameTeam(Minecraft minecraft, Player player) {
        if (Teams.isSameTeam(player)) return true;
        var ownTeam = minecraft.player == null ? null : minecraft.player.getTeam();
        var otherTeam = player.getTeam();
        return ownTeam != null && otherTeam != null
                && (ownTeam == otherTeam || ownTeam.getName().equals(otherTeam.getName()));
    }
}
