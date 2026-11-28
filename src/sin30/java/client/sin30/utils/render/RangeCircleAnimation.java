package client.sin30.utils.render;

import net.minecraft.util.Mth;

/** Shared fade-and-scale transition for world-space range circles. */
public final class RangeCircleAnimation {
    private static final float SHOW_RESPONSE = 15.0f;
    private static final float HIDE_RESPONSE = 12.0f;
    private float visibility;
    private long lastFrameNanos;

    public float update(boolean visible) {
        long now = System.nanoTime();
        float deltaSeconds = this.lastFrameNanos == 0L
                ? 1.0f / 60.0f
                : Math.min(0.05f, (now - this.lastFrameNanos) / 1_000_000_000.0f);
        this.lastFrameNanos = now;

        float target = visible ? 1.0f : 0.0f;
        float response = visible ? SHOW_RESPONSE : HIDE_RESPONSE;
        float follow = 1.0f - (float)Math.exp(-response * deltaSeconds);
        this.visibility += (target - this.visibility) * follow;
        if (Math.abs(target - this.visibility) < 0.002f) {
            this.visibility = target;
        }
        return this.visibility;
    }

    public float opacity() {
        float value = Mth.clamp(this.visibility, 0.0f, 1.0f);
        return value * value * (3.0f - 2.0f * value);
    }

    public float radiusScale() {
        return 0.82f + 0.18f * this.opacity();
    }

    public boolean isHidden() {
        return this.visibility <= 0.0f;
    }

    public void reset(float visibility) {
        this.visibility = Mth.clamp(visibility, 0.0f, 1.0f);
        this.lastFrameNanos = 0L;
    }
}
