package client.sin30.utils.misc;

import client.sin30.ClientBase;
import java.util.function.LongSupplier;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/** Four-voice wooden-button UI sound, shared across each batch of toggles. */
public final class ModuleToggleSound extends ClientBase {
    private static final long BATCH_NANOS = 100_000_000L;
    private final LongSupplier clock;
    private long lastPlayed;
    private boolean hasPlayed;

    public ModuleToggleSound() { this(System::nanoTime); }
    ModuleToggleSound(LongSupplier clock) { this.clock = clock; }

    public synchronized void play(boolean enabled) {
        if (mc == null || mc.player == null) return;
        var sounds = mc.getSoundManager();
        if (sounds == null) return;
        long now = clock.getAsLong();
        if (hasPlayed && now - lastPlayed < BATCH_NANOS) return;
        lastPlayed = now;
        hasPlayed = true;
        for (int voice = 0; voice < 4; voice++) {
            sounds.play(SimpleSoundInstance.forUI(enabled
                    ? SoundEvents.WOODEN_BUTTON_CLICK_ON : SoundEvents.WOODEN_BUTTON_CLICK_OFF,
                    enabled ? 1.3f : .8f, 1f));
        }
    }
}
