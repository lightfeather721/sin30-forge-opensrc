package client.sin30.event.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import lombok.Generated;
import client.sin30.event.EventMarker;

public record RenderEvent(PoseStack poseStack, float partialTick, org.joml.Matrix4f projection)
        implements EventMarker {
    public RenderEvent(PoseStack poseStack, float partialTick) {
        this(poseStack, partialTick, new org.joml.Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix()));
    }
    @Override
    @Generated
    public PoseStack poseStack() {
        return this.poseStack;
    }

    @Override
    @Generated
    public float partialTick() {
        return this.partialTick;
    }

    @Generated
    public RenderEvent {
    }
}
