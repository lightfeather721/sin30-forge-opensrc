package client.sin30.render.sin30;

import java.util.Map;

/** The upstream mask -> blur/composite or liquid-metal -> alpha-blit pipeline. */
public final class Sin30Glow implements AutoCloseable {
    private final Sin30Render library;
    private final Sin30Framebuffer mask = new Sin30Framebuffer(true);
    public Sin30Glow(Sin30Render library) { this.library = library; }
    public Sin30Framebuffer.Surface begin(int width, int height) {
        mask.resize(width, height); mask.clear(); return mask.surface();
    }
    public void compose(Sin30Framebuffer.Surface scene, boolean fill, boolean outline, float radius, float intensity, float seconds) {
        var chain = library.chain(fill ? "sin30_glow_fill" : "sin30_glow_outline");
        chain.resize(scene.width(), scene.height());
        chain.target("final").copyFrom(mask.surface(), false);
        if (fill) {
            chain.uniform("sin30_glow_liquid_metal", "BaseColor", 1, 1, 1, intensity / 100);
            chain.uniform("sin30_glow_liquid_metal", "EffectData", seconds, 0, 0, 0);
        } else {
            chain.uniform("sin30_glow_blur", "Radius", radius);
            chain.uniform("sin30_glow_composite", "Intensity", intensity / 100);
            chain.uniform("sin30_glow_composite", "OutlineEnabled", outline ? 1 : 0);
        }
        chain.process(scene, seconds);
        library.composite("sin30_hand_blit", scene, Map.of("Sampler0", chain.target("swap").surface().texture()), p -> { });
    }
    @Override public void close() { mask.close(); }
}
