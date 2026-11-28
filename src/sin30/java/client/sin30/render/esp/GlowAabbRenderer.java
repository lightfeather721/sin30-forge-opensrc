package client.sin30.render.esp;

import client.sin30.Sin30Client;
import client.sin30.event.impl.RenderEvent;
import client.sin30.render.sin30.Sin30Glow;
import client.sin30.render.sin30.Sin30Minecraft;
import client.sin30.utils.render.RenderUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Shared world AABB mask pass for BedESP and other Sin30 block ESPs.
 * Boxes are written to the Sin30 mask/blur/composite path;
 * no line-width or immediate screen-space halo is used.
 */
public final class GlowAabbRenderer implements AutoCloseable {
    public record Box(AABB bounds, int color) {
        public Box {
            if (bounds == null) throw new IllegalArgumentException("bounds");
        }
    }

    private Sin30Glow glow;

    /**
     * Render an AABB mask through the shared GlowESP blur/composite path.
     *
     * @param outline whether the bright one-pixel/core outline is composited;
     *                 the soft blurred halo remains active when false
     */
    public void render(RenderEvent event, List<Box> boxes, boolean fill, boolean outline,
                       float radius, float intensity) {
        if (event == null || boxes == null || boxes.isEmpty() || Sin30Client.instance == null) return;
        try (var state = new Sin30Minecraft.GameState()) {
            var scene = Sin30Minecraft.mainTarget();
            if (glow == null) glow = new Sin30Glow(Sin30Client.instance.getSin30Render());
            var mask = glow.begin(scene.width(), scene.height());
            mask.bind();

            PoseStack poses = event.poseStack();
            var camera = client.sin30.ClientBase.mc.gameRenderer.getMainCamera().getPosition();
            poses.pushPose();
            try {
                poses.translate(-camera.x, -camera.y, -camera.z);
                RenderSystem.disableCull();
                RenderSystem.enableDepthTest();
                RenderSystem.depthFunc(org.lwjgl.opengl.GL33.GL_LEQUAL);
                RenderSystem.depthMask(true);
                for (Box box : boxes) {
                    int color = box.color();
                    RenderSystem.setShaderColor((color >>> 16 & 255) / 255.0f,
                            (color >>> 8 & 255) / 255.0f, (color & 255) / 255.0f,
                            (color >>> 24 & 255) / 255.0f);
                    RenderUtil.drawSolidBox(box.bounds(), poses);
                }
            } finally {
                poses.popPose();
                RenderSystem.setShaderColor(1, 1, 1, 1);
                RenderSystem.enableCull();
            }
            glow.compose(scene, fill, outline, radius, intensity,
                    (System.nanoTime() % 1_000_000_000_000L) / 1_000_000_000.0f);
        }
    }

    /** Backward-compatible overload with the bright outline enabled. */
    public void render(RenderEvent event, List<Box> boxes, boolean fill, float radius, float intensity) {
        render(event, boxes, fill, true, radius, intensity);
    }

    @Override public void close() {
        if (glow != null) {
            glow.close();
            glow = null;
        }
    }
}
