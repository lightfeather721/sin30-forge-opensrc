package client.sin30.gui.click;

import client.sin30.hud.HudLayout;
import client.sin30.hud.HudRenderer;
import client.sin30.modules.impl.movement.Scaffold;
import client.sin30.render.Renderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Scaffold's stock display shares the ClickGUI material, typography and HUD editor. */
public final class ScaffoldCounterCard {
    private static final float WIDTH = 176, HEIGHT = 44;
    public record Stock(ItemStack block, int hotbar, int total, int activationHotbar) {
        public Stock(ItemStack block, int hotbar, int total) {
            this(block, hotbar, total, hotbar);
        }
        float hotbarFraction() {
            return activationHotbar <= 0 ? 0
                    : Math.max(0, Math.min(1, hotbar / (float) activationHotbar));
        }
    }
    private static final CardTransition<Stock> transition = new CardTransition<>();
    private ScaffoldCounterCard() { }
    public static void resetAnimation() { transition.clear(); }
    public static HudLayout.Size size() { return new HudLayout.Size(WIDTH, HEIGHT); }
    public static Stock stock(boolean preview) {
        if (preview) return new Stock(new ItemStack(Items.STONE), 64, 256, 64);
        Scaffold module = Scaffold.INSTANCE;
        Minecraft mc = Minecraft.getInstance();
        if (module == null || !module.isEnabled() || !module.blockCounter.getValue()
                || mc.player == null || mc.level == null || mc.options.renderDebug) return null;
        return new Stock(module.getPlacementBlock(), module.getHotbarBlockCount(), module.getTotalBlockCount(),
                module.getActivationHotbarBlockCount());
    }
    public static void render(GuiGraphics graphics, HudRenderer.Widget widget) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null || mc.options.renderDebug) { resetAnimation(); return; }
        Stock stock = stock(false);
        if (stock != null) stock = new Stock(stock.block().copy(), stock.hotbar(), stock.total(), stock.activationHotbar());
        var frame = transition.sample(stock, mc.level, System.nanoTime());
        if (frame == null || frame.visibility() <= .001f) return;
        Renderer.render(graphics, canvas -> {
            CanvasUiDraw draw = new CanvasUiDraw();
            draw.begin(canvas, graphics, false); draw.preparePanels();
            draw(draw, widget, frame.content(), frame.visibility());
        });
    }
    static void draw(UiDraw draw, HudRenderer.Widget widget, Stock stock) {
        draw(draw, widget, stock, 1);
    }
    static void draw(UiDraw draw, HudRenderer.Widget widget, Stock stock, float visibility) {
        if (stock == null || visibility <= .001f) return;
        var bounds = widget.bounds();
        try (var scope = draw.push()) {
            draw.translate(bounds.x() + bounds.width() / 2,
                    bounds.y() + bounds.height() / 2 - (1 - visibility) * 6 * bounds.scale());
            draw.scale(bounds.scale() * (.96f + .04f * visibility));
            draw.translate(-WIDTH / 2, -HEIGHT / 2); draw.opacity(visibility);
            int accent = stock.hotbar() > 0 ? UiTheme.ACCENT : UiTheme.ORANGE;
            draw.panel(0, 0, WIDTH, HEIGHT, UiTheme.RADIUS, UiTheme.WINDOW, 1);
            draw.outline(.5f, .5f, WIDTH - 1, HEIGHT - 1, UiTheme.RADIUS, .5f,
                    UiTheme.alpha(UiTheme.GROUP_BORDER, .6f));
            HudProgressFill.draw(draw, 1, 1, WIDTH - 2, HEIGHT - 2,
                    stock.hotbarFraction(), accent);
            draw.item(stock.block(), 8, 12, 20);
            draw.textMid("Scaffold", 34, 12, UiTheme.title(), UiTheme.TITLE);
            if (stock.total() == 0) {
                draw.textMid("No blocks", 34, 28, UiTheme.label(), accent);
            } else {
                String count = Integer.toString(stock.hotbar());
                draw.textMid(count, 34, 28, UiTheme.label(), accent);
                draw.textMid(" / " + stock.total() + " blocks", 34 + UiTheme.label().width(count), 28,
                        UiTheme.label(), UiTheme.LABEL);
            }
        }
    }
}
