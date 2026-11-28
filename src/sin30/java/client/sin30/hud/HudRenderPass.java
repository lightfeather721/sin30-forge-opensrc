package client.sin30.hud;

import client.sin30.modules.impl.render.Hud;
import client.sin30.render.sin30.Sin30Effects;
import client.sin30.render.sin30.Sin30Framebuffer;

/**
 * Marks the in-game HUD draw pass so the panel froster knows whether it is allowed to run.
 *
 * <p>Every HUD card builds its own canvas and calls {@code preparePanels()}, and that used to
 * capture and downsample the whole framebuffer once per card per frame.  With blur disabled the
 * capture is skipped entirely and panels fall back to flat rounded rectangles, so the GUI screens
 * (which draw outside this pass) keep their frosted look.  With blur enabled the snapshot is shared
 * for the whole pass, so a HUD with ten cards costs one capture instead of ten.</p>
 */
public final class HudRenderPass {
    private static int depth;
    private static Sin30Framebuffer.Surface cachedBlur;
    private static Sin30Framebuffer.Surface cachedSource;

    private HudRenderPass() {
    }

    public static void begin() {
        depth++;
        cachedBlur = null;
        cachedSource = null;
    }

    public static void end() {
        if (depth > 0) depth--;
        if (depth == 0) {
            cachedBlur = null;
            cachedSource = null;
        }
    }

    public static boolean active() {
        return depth > 0;
    }

    /** Snapshot shared by every card of this pass; outside the pass each caller keeps its own. */
    public static Sin30Framebuffer.Surface panelBlur(Sin30Effects effects, Sin30Framebuffer.Surface scene) {
        if (depth <= 0) return effects.preparePanelBlur(scene);
        if (cachedBlur != null && cachedSource == scene) return cachedBlur;
        cachedBlur = effects.preparePanelBlur(scene);
        cachedSource = scene;
        return cachedBlur;
    }

    /** False only inside the HUD pass when the user disabled blur. */
    public static boolean panelBlurAllowed() {
        if (depth <= 0) return true;
        Hud hud = Hud.active();
        return hud == null || hud.blur.getValue();
    }

    /** Opacity multiplier for HUD panels; 1.0 everywhere else and whenever blur is on. */
    public static float panelOpacity() {
        if (depth <= 0) return 1.0f;
        Hud hud = Hud.active();
        if (hud == null || hud.blur.getValue()) return 1.0f;
        float percent = hud.opacity.getValue().floatValue();
        return Math.max(0.0f, Math.min(1.0f, percent / 100.0f));
    }
}
