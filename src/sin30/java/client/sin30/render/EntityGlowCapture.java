package client.sin30.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultedVertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.awt.Color;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import client.sin30.utils.misc.ReflectionUtil;

/** Captures full, flat-colored entity silhouettes for Sin30's bloom pass. */
public final class EntityGlowCapture {
    private final Minecraft minecraft = Minecraft.getInstance();
    private final OutlineOnlyBufferSource outlineBuffers = new OutlineOnlyBufferSource();
    private TextureTarget target;
    private boolean ready;

    public int capture(PoseStack poseStack, float partialTick, Iterable<Entity> entities,
                       Predicate<Entity> filter, Function<Entity, Color> colorProvider) {
        return this.capture(poseStack, partialTick, entities, filter, colorProvider,
                entity -> new Vec3(Mth.lerp(partialTick, entity.xOld, entity.getX()),
                        Mth.lerp(partialTick, entity.yOld, entity.getY()),
                        Mth.lerp(partialTick, entity.zOld, entity.getZ())));
    }

    public int capture(PoseStack poseStack, float partialTick, Iterable<Entity> entities,
                       Predicate<Entity> filter, Function<Entity, Color> colorProvider,
                       Function<Entity, Vec3> positionProvider) {
        if (this.minecraft.level == null || this.minecraft.levelRenderer == null) {
            this.ready = false;
            return 0;
        }

        int width = Math.max(1, this.minecraft.getWindow().getWidth());
        int height = Math.max(1, this.minecraft.getWindow().getHeight());
        this.ensureTarget(width, height);

        RenderTarget originalEntityTarget = this.minecraft.levelRenderer.entityTarget();
        int previousFramebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int[] previousViewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, previousViewport);
        int rendered = 0;

        this.target.setClearColor(0.0f, 0.0f, 0.0f, 0.0f);
        this.target.clear(Minecraft.ON_OSX);
        ReflectionUtil.setInstanceField(this.minecraft.levelRenderer, this.target,
                "entityTarget", "net/minecraft/client/renderer/LevelRenderer");

        try {
            EntityRenderDispatcher dispatcher = this.minecraft.getEntityRenderDispatcher();
            Vec3 camera = this.minecraft.gameRenderer.getMainCamera().getPosition();
            for (Entity entity : entities) {
                if (!filter.test(entity)) continue;
                Color color = colorProvider.apply(entity);
                if (color == null || color.getAlpha() <= 0) continue;

                this.outlineBuffers.setColor(color.getRed(), color.getGreen(), color.getBlue(), color.getAlpha());
                Vec3 position = positionProvider.apply(entity);
                if (position == null) continue;
                double x = position.x - camera.x;
                double y = position.y - camera.y;
                double z = position.z - camera.z;
                float yaw = Mth.lerp(partialTick, entity.yRotO, entity.getYRot());
                boolean invisible = entity.isInvisible();
                entity.setInvisible(false);
                try {
                    dispatcher.render(entity, x, y, z, yaw, partialTick, poseStack,
                            this.outlineBuffers, dispatcher.getPackedLightCoords(entity, partialTick));
                    rendered++;
                } finally {
                    entity.setInvisible(invisible);
                }
            }
            this.outlineBuffers.endBatch();
            this.ready = rendered > 0;
            return rendered;
        } finally {
            ReflectionUtil.setInstanceField(this.minecraft.levelRenderer, originalEntityTarget,
                    "entityTarget", "net/minecraft/client/renderer/LevelRenderer");
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFramebuffer);
            GL11.glViewport(previousViewport[0], previousViewport[1], previousViewport[2], previousViewport[3]);
        }
    }

    public boolean isReady() {
        return this.ready && this.target != null;
    }

    public int getTextureId() {
        return this.target == null ? 0 : this.target.getColorTextureId();
    }

    public int getWidth() {
        return this.target == null ? 0 : this.target.width;
    }

    public int getHeight() {
        return this.target == null ? 0 : this.target.height;
    }

    public void clearReady() {
        this.ready = false;
    }

    public void close() {
        this.ready = false;
        if (this.target != null) {
            this.target.destroyBuffers();
            this.target = null;
        }
    }

    private void ensureTarget(int width, int height) {
        if (this.target == null) {
            this.target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
            this.target.setClearColor(0.0f, 0.0f, 0.0f, 0.0f);
        } else if (this.target.width != width || this.target.height != height) {
            this.target.resize(width, height, Minecraft.ON_OSX);
        }
    }

    private static final class OutlineOnlyBufferSource implements MultiBufferSource {
        private final MultiBufferSource.BufferSource buffers =
                MultiBufferSource.immediate(new BufferBuilder(256));
        private int red = 255;
        private int green = 255;
        private int blue = 255;
        private int alpha = 255;

        public void setColor(int red, int green, int blue, int alpha) {
            this.red = red;
            this.green = green;
            this.blue = blue;
            this.alpha = alpha;
        }

        @Override
        public VertexConsumer getBuffer(RenderType renderType) {
            Optional<RenderType> outline = renderType.isOutline()
                    ? Optional.of(renderType) : renderType.outline();
            if (outline.isEmpty()) return DiscardingVertexConsumer.INSTANCE;
            return new FlatColorVertexConsumer(this.buffers.getBuffer(outline.get()),
                    this.red, this.green, this.blue, this.alpha);
        }

        public void endBatch() {
            this.buffers.endBatch();
        }
    }

    private static final class FlatColorVertexConsumer extends DefaultedVertexConsumer {
        private final VertexConsumer delegate;
        private final int red;
        private final int green;
        private final int blue;
        private final int alpha;
        private double x;
        private double y;
        private double z;
        private float u;
        private float v;

        private FlatColorVertexConsumer(VertexConsumer delegate, int red, int green, int blue, int alpha) {
            this.delegate = delegate;
            this.red = red;
            this.green = green;
            this.blue = blue;
            this.alpha = alpha;
            super.defaultColor(red, green, blue, alpha);
        }

        @Override
        public void defaultColor(int red, int green, int blue, int alpha) {
        }

        @Override
        public void unsetDefaultColor() {
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            this.u = u;
            this.v = v;
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            return this;
        }

        @Override
        public void endVertex() {
            this.delegate.vertex(this.x, this.y, this.z)
                    .color(this.red, this.green, this.blue, this.alpha)
                    .uv(this.u, this.v)
                    .endVertex();
        }

        @Override
        public void vertex(float x, float y, float z, float red, float green, float blue, float alpha,
                           float u, float v, int overlay, int light, float normalX, float normalY, float normalZ) {
            this.delegate.vertex(x, y, z)
                    .color(this.red, this.green, this.blue, this.alpha)
                    .uv(u, v)
                    .endVertex();
        }
    }

    private enum DiscardingVertexConsumer implements VertexConsumer {
        INSTANCE;

        @Override public VertexConsumer vertex(double x, double y, double z) { return this; }
        @Override public VertexConsumer color(int red, int green, int blue, int alpha) { return this; }
        @Override public VertexConsumer uv(float u, float v) { return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
        @Override public VertexConsumer uv2(int u, int v) { return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { return this; }
        @Override public void endVertex() { }
        @Override public void defaultColor(int red, int green, int blue, int alpha) { }
        @Override public void unsetDefaultColor() { }
    }
}

