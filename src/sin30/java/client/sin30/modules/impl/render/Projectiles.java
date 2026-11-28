package client.sin30.modules.impl.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import client.sin30.event.EventTarget;
import client.sin30.event.EventPriority;
import client.sin30.event.impl.RenderEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.render.GlowBloomShader;
import client.sin30.render.EntityGlowCapture;
import client.sin30.settings.impl.BooleanSetting;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.LingeringPotionItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.SplashPotionItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Displays sin30's red trajectory for held and already flying projectiles. */
public final class Projectiles extends Module {
    public static final int SIN30_RED = 0xFFFF615A;

    public final BooleanSetting showArrows = new BooleanSetting("Show Arrows", true);
    public final BooleanSetting showPearls = new BooleanSetting("Show Pearls", true);
    public final BooleanSetting showPotions = new BooleanSetting("Show Potions", false);
    public final BooleanSetting showEggs = new BooleanSetting("Show Eggs", false);
    public final BooleanSetting showSnowballs = new BooleanSetting("Show Snowballs", false);
    private final EntityGlowCapture targetGlowCapture = new EntityGlowCapture();
    private final GlowBloomShader targetGlowShader = new GlowBloomShader();

    public record SimulationResult(List<Vec3> path, HitResult hitResult) { }

    public Projectiles() {
        super("Projectiles", Category.RENDER);
    }

    @EventTarget(EventPriority.LOWEST)
    public void onRender(RenderEvent event) {
        if (mc.player == null || mc.level == null || mc.gameRenderer == null) return;
        SimulationResult held = simulateHeldTrajectory(event.partialTick());
        renderTargetGlow(event, held == null ? null : held.hitResult());
        PoseStack poses = event.poseStack();
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        poses.pushPose();
        poses.translate(-camera.x, -camera.y, -camera.z);
        prepareState();
        try {
            renderFlyingProjectiles(poses);
            if (held != null && held.path().size() >= 2) {
                renderPath(poses, held.path(), SIN30_RED);
                renderHit(poses, held.hitResult(), event.partialTick());
            }
        } finally {
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
            poses.popPose();
        }
    }

    private void renderTargetGlow(RenderEvent event, HitResult hit) {
        if (!(hit instanceof EntityHitResult entityHit) || !entityHit.getEntity().isAlive()) return;
        try {
            Entity target = entityHit.getEntity();
            int rendered = targetGlowCapture.capture(event.poseStack(), event.partialTick(), List.of(target),
                    ignored -> true, ignored -> new java.awt.Color(SIN30_RED, true));
            if (rendered > 0 && targetGlowCapture.isReady()) {
                targetGlowShader.render(targetGlowCapture.getTextureId(), targetGlowCapture.getWidth(),
                        targetGlowCapture.getHeight(), 14.0f, 2.0f, 1.0f);
            }
        } catch (RuntimeException error) {
            targetGlowCapture.clearReady();
        }
    }

    private void prepareState() {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
    }

    private void renderFlyingProjectiles(PoseStack poses) {
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof Projectile projectile) || !projectile.isAlive() || !shouldRender(projectile)) continue;
            SimulationResult result = simulateProjectile(projectile);
            if (result != null && result.path().size() >= 2) renderPath(poses, result.path(), SIN30_RED);
        }
    }

    private boolean shouldRender(Projectile projectile) {
        if (projectile instanceof AbstractArrow) return showArrows.getValue();
        if (projectile instanceof ThrownEnderpearl) return showPearls.getValue();
        if (projectile instanceof ThrownPotion) return showPotions.getValue();
        if (projectile instanceof ThrownEgg) return showEggs.getValue();
        if (projectile instanceof Snowball) return showSnowballs.getValue();
        return false;
    }

    private SimulationResult simulateHeldTrajectory(float partial) {
        ItemStack stack = heldStack();
        if (stack.isEmpty() || !isTrajectoryItem(stack.getItem())) return null;
        Item item = stack.getItem();
        Player player = mc.player;
        Vec3 eye = new Vec3(
                Mth.lerp(partial, player.xOld, player.getX()),
                Mth.lerp(partial, player.yOld, player.getY()) + player.getEyeHeight() - .1,
                Mth.lerp(partial, player.zOld, player.getZ()));
        Vec3 direction = Vec3.directionFromRotation(
                Mth.lerp(partial, player.xRotO, player.getXRot()),
                Mth.lerp(partial, player.yRotO, player.getYRot()));
        int elapsed = player.isUsingItem() && (item instanceof BowItem || item instanceof CrossbowItem)
                ? 72000 - player.getUseItemRemainingTicks() : 0;
        double speed = item instanceof BowItem || item instanceof CrossbowItem
                ? launchSpeed(item, elapsed) : 1.5;
        return simulate(eye, direction.scale(speed), gravity(item), .99, player);
    }

    private SimulationResult simulateProjectile(Projectile projectile) {
        return simulate(projectile.position(), projectile.getDeltaMovement(), gravity(projectile),
                projectile.isInWater() ? .8 : .99, projectile);
    }

    private SimulationResult simulate(Vec3 position, Vec3 velocity, double gravity,
                                      double drag, Entity owner) {
        List<Vec3> path = new ArrayList<>(256);
        Vec3 current = position;
        Vec3 motion = velocity;
        for (int step = 0; step < 1000; step++) {
            Vec3 next = current.add(motion);
            path.add(current);
            HitResult hit = trace(current, next, owner);
            if (hit.getType() != HitResult.Type.MISS) {
                path.add(hit.getLocation());
                return new SimulationResult(List.copyOf(path), hit);
            }
            current = next;
            if (current.y < mc.level.getMinBuildHeight() - 10) break;
            motion = motion.scale(drag).add(0, -gravity, 0);
        }
        return new SimulationResult(List.copyOf(path), null);
    }

    private HitResult trace(Vec3 start, Vec3 end, Entity owner) {
        BlockHitResult block = mc.level.clip(new net.minecraft.world.level.ClipContext(
                start, end, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, owner));
        HitResult best = block.getType() == HitResult.Type.MISS ? null : block;
        double bestDistance = best == null ? Double.POSITIVE_INFINITY : start.distanceToSqr(best.getLocation());
        AABB search = new AABB(start, end).inflate(1.0);
        for (Entity entity : mc.level.getEntities(owner, search,
                candidate -> candidate instanceof LivingEntity && candidate != owner && candidate.isPickable())) {
            Optional<Vec3> point = entity.getBoundingBox().inflate(.3).clip(start, end);
            if (point.isEmpty()) continue;
            double distance = start.distanceToSqr(point.get());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = new EntityHitResult(entity, point.get());
            }
        }
        return best == null ? new HitResult(end) {
            @Override public Type getType() { return Type.MISS; }
        } : best;
    }

    private void renderPath(PoseStack poses, List<Vec3> path, int color) {
        Matrix4f matrix = poses.last().pose();
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        builder.begin(VertexFormat.Mode.DEBUG_LINE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        float red = ((color >>> 16) & 0xFF) / 255.0f;
        float green = ((color >>> 8) & 0xFF) / 255.0f;
        float blue = (color & 0xFF) / 255.0f;
        float alpha = ((color >>> 24) & 0xFF) / 255.0f;
        for (Vec3 point : path) {
            builder.vertex(matrix, (float) point.x, (float) point.y, (float) point.z)
                    .color(red, green, blue, alpha).endVertex();
        }
        BufferUploader.drawWithShader(builder.end());
    }

    private void renderHit(PoseStack poses, HitResult hit, float partial) {
        if (hit == null || hit.getType() == HitResult.Type.MISS) return;
        RenderSystem.setShaderColor(1, 1, 1, 1);
        if (hit instanceof BlockHitResult block) {
            Vec3 center = block.getLocation().add(
                    block.getDirection().getStepX() * .006,
                    block.getDirection().getStepY() * .006,
                    block.getDirection().getStepZ() * .006);
            drawFaceCircle(poses, center, block.getDirection(), .28f, 0xA0FF615A);
        } else if (hit instanceof EntityHitResult entityHit && entityHit.getEntity().isAlive()) {
            Entity entity = entityHit.getEntity();
            double x = Mth.lerp(partial, entity.xOld, entity.getX());
            double y = Mth.lerp(partial, entity.yOld, entity.getY());
            double z = Mth.lerp(partial, entity.zOld, entity.getZ());
            AABB bounds = entity.getBoundingBox().move(x - entity.getX(), y - entity.getY(), z - entity.getZ());
            drawFaceCircle(poses, new Vec3(bounds.getCenter().x, bounds.minY + .006, bounds.getCenter().z),
                    Direction.UP, (float) Math.max(.2, entity.getBbWidth() * .45), 0xA0FF615A);
        }
    }

    private void drawFaceCircle(PoseStack poses, Vec3 center, Direction normal, float radius, int color) {
        Matrix4f matrix = poses.last().pose();
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        builder.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        float red = ((color >>> 16) & 0xFF) / 255.0f;
        float green = ((color >>> 8) & 0xFF) / 255.0f;
        float blue = (color & 0xFF) / 255.0f;
        float alpha = ((color >>> 24) & 0xFF) / 255.0f;
        Vec3 n = new Vec3(normal.getStepX(), normal.getStepY(), normal.getStepZ());
        Vec3 up = Math.abs(n.y) > .9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 tangent = n.cross(up).normalize();
        Vec3 bitangent = n.cross(tangent).normalize();
        builder.vertex(matrix, (float) center.x, (float) center.y, (float) center.z)
                .color(red, green, blue, alpha).endVertex();
        for (int i = 0; i <= 40; i++) {
            double angle = Math.PI * 2 * i / 40.0;
            Vec3 point = center.add(tangent.scale(Math.cos(angle) * radius))
                    .add(bitangent.scale(Math.sin(angle) * radius));
            builder.vertex(matrix, (float) point.x, (float) point.y, (float) point.z)
                    .color(red, green, blue, alpha).endVertex();
        }
        BufferUploader.drawWithShader(builder.end());
    }

    private ItemStack heldStack() {
        ItemStack main = mc.player.getMainHandItem();
        return isTrajectoryItem(main.getItem()) ? main : mc.player.getOffhandItem();
    }

    static boolean isTrajectoryItem(Item item) {
        return item instanceof BowItem || item instanceof CrossbowItem
                || item instanceof SnowballItem || item instanceof EggItem
                || item instanceof EnderpearlItem || item instanceof SplashPotionItem
                || item instanceof LingeringPotionItem || item instanceof FishingRodItem
                || item instanceof TridentItem;
    }

    static double launchSpeed(Item item, int elapsedTicks) {
        if (item instanceof BowItem || item instanceof CrossbowItem) {
            if (item instanceof CrossbowItem) return 3.0;
            float draw = Mth.clamp(elapsedTicks / 20.0f, 0.0f, 1.0f);
            float power = (draw * draw + draw * 2.0f) / 3.0f;
            if (power <= .1f) power = 1.0f;
            return power * 3.0;
        }
        return 1.5;
    }

    private static double gravity(Item item) {
        if (item instanceof BowItem || item instanceof CrossbowItem) return .05;
        if (item instanceof PotionItem) return .4;
        if (item instanceof FishingRodItem) return .15;
        if (item instanceof TridentItem) return .015;
        return .03;
    }

    private static double gravity(Projectile projectile) {
        if (projectile instanceof AbstractArrow) return .05;
        if (projectile instanceof ThrownPotion) return .4;
        if (projectile instanceof FishingHook) return .15;
        return .03;
    }

    @Override
    protected void onDisable() {
        targetGlowCapture.close();
        targetGlowShader.close();
    }
}
