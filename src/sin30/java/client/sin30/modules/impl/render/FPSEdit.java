package client.sin30.modules.impl.render;

import java.util.concurrent.ThreadLocalRandom;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.NumberSetting;

/** Replaces the value exposed by Minecraft#getFps without changing render timing. */
public final class FPSEdit extends Module {
    public static FPSEdit INSTANCE;

    public final NumberSetting minFps = new NumberSetting("Min FPS", 60, 1, 1000, 1);
    public final NumberSetting maxFps = new NumberSetting("Max FPS", 120, 1, 1000, 1);

    private static final long MIN_SAMPLE_INTERVAL_NANOS = 350_000_000L;
    private static final long MAX_SAMPLE_INTERVAL_NANOS = 900_000_000L;
    private static final int MAX_SUPPORTED_FPS = 1000;
    private volatile int sampledFps = 60;
    private volatile long nextSampleNanos;

    public FPSEdit() {
        super("FPSEdit", Category.RENDER);
        INSTANCE = this;
        this.sampledFps = this.getLowerBound();
        this.nextSampleNanos = 0L;
    }

    @Override
    protected void onEnable() {
        this.sampleNow(System.nanoTime());
    }

    @Override
    protected void onDisable() {
        this.nextSampleNanos = 0L;
    }

    /** Returns the value that should be exposed to callers of Minecraft#getFps. */
    public int getDisplayedFps(int actualFps) {
        if (!this.isEnabled()) {
            return actualFps;
        }

        long now = System.nanoTime();
        if (now >= this.nextSampleNanos) {
            this.sampleNow(now);
        }
        return this.sampledFps;
    }

    /** Entry point used by the bytecode hook for Minecraft's private FPS cache. */
    public static int hookFpsValue(int actualFps) {
        FPSEdit fakeFps = INSTANCE;
        return fakeFps == null ? actualFps : fakeFps.getDisplayedFps(actualFps);
    }

    private synchronized void sampleNow(long now) {
        int lower = this.getLowerBound();
        int upper = this.getUpperBound(lower);
        this.sampledFps = ThreadLocalRandom.current().nextInt(lower, upper + 1);
        long interval = ThreadLocalRandom.current().nextLong(
                MIN_SAMPLE_INTERVAL_NANOS,
                MAX_SAMPLE_INTERVAL_NANOS + 1L);
        this.nextSampleNanos = now + interval;
    }

    private int getLowerBound() {
        return this.clamp(this.minFps.getValue().intValue());
    }

    private int getUpperBound(int lower) {
        return Math.max(lower, this.clamp(this.maxFps.getValue().intValue()));
    }

    private int clamp(int value) {
        return Math.max(1, Math.min(MAX_SUPPORTED_FPS, value));
    }
}
