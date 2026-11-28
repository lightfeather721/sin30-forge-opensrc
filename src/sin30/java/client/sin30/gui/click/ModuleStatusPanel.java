package client.sin30.gui.click;

import client.sin30.hud.HudLayout;
import client.sin30.hud.HudRenderer;
import client.sin30.modules.Module;
import client.sin30.modules.Category;
import client.sin30.modules.impl.combat.AntiKB;
import client.sin30.modules.impl.combat.antikb.AttackReduceVelocityMode;
import client.sin30.modules.impl.combat.antikb.NoXZMode;
import client.sin30.modules.impl.movement.Scaffold;
import client.sin30.modules.impl.world.BlockIn;
import client.sin30.modules.impl.world.AutoProtectBed;
import client.sin30.modules.impl.world.GrimDisabler;
import client.sin30.modules.impl.world.Nuker;
import client.sin30.render.Renderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;

/** One editable surface for module status, ordered by the actual enable transaction. */
public final class ModuleStatusPanel {
    static final float WIDTH = 232, ROW_HEIGHT = 44;
    enum Kind { SCAFFOLD, ALINK, BLOCKIN, BEDDEFENDER, NUKER, GRIMDISABLER }
    record Content(Kind kind, long order, String title, String detail, String metric,
                   float progress, ItemStack item, boolean warning, ScaffoldCounterCard.Stock stock) {
        Content(Kind kind, long order, String title, String detail, String metric,
                float progress, ItemStack item, boolean warning) {
            this(kind, order, title, detail, metric, progress, item, warning, null);
        }
    }
    record Row(Content content, float y, float visibility, ScaffoldCounterRoll.Frame counter) {
        Row(Content content, float y, float visibility) {
            this(content, y, visibility, content.stock() == null ? null : ScaffoldCounterRoll.Frame.still(content.stock()));
        }
    }
    record Frame(List<Row> rows, float height, float visibility) { }
    static final class Animation {
        private final Map<Kind, CardTransition<Content>> transitions = new HashMap<>();
        private final ScaffoldCounterRoll counter = new ScaffoldCounterRoll();
        Animation() { for (Kind kind : Kind.values()) transitions.put(kind, new CardTransition<>()); }
        Frame sample(List<Content> contents, Object session, long now) {
            List<CardTransition.Frame<Content>> active = new ArrayList<>();
            for (Kind kind : Kind.values()) {
                Content next = contents.stream().filter(c -> c.kind() == kind).findFirst().orElse(null);
                var frame = transitions.get(kind).sample(next, session, now);
                if (frame != null && frame.visibility() > .001f) active.add(frame);
            }
            active.sort(Comparator.comparingLong(f -> f.content().order()));
            List<Row> rows = new ArrayList<>();
            float y = 0, visibility = 0;
            for (var frame : active) {
                var content = frame.content();
                var digits = content.stock() == null ? null : counter.sample(content.stock(), session, content.order(), now);
                rows.add(new Row(content, y, frame.visibility(), digits));
                y += ROW_HEIGHT * frame.visibility();
                visibility = Math.max(visibility, frame.visibility());
            }
            if (rows.stream().noneMatch(row -> row.counter() != null)) counter.clear();
            return new Frame(List.copyOf(rows), y, visibility);
        }
        void clear() { transitions.values().forEach(CardTransition::clear); counter.clear(); }
    }
    private static final Animation animation = new Animation();
    private static Frame frame = new Frame(List.of(), 0, 0);
    private ModuleStatusPanel() { }
    public static void resetAnimation() { animation.clear(); frame = new Frame(List.of(), 0, 0); }
    public static HudLayout.Size size() { return new HudLayout.Size(WIDTH, ROW_HEIGHT * Kind.values().length); }
    public static HudLayout.Size liveSize() { return new HudLayout.Size(WIDTH, Math.max(1, frame.height())); }
    public static void prepare() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null || mc.options.renderDebug) { resetAnimation(); return; }
        frame = animation.sample(contents(), mc.level, System.nanoTime());
    }
    private static long order(Module module) { return module.getEnabledOrder(); }
    static List<Content> contents() {
        List<Content> result = new ArrayList<>();
        var stock = ScaffoldCounterCard.stock(false);
        if (stock != null) result.add(scaffold(stock, order(Scaffold.INSTANCE)));
        var kb = AntiKB.INSTANCE;
        var link = AttackReduceVelocityMode.INSTANCE;
        boolean attackReduceLink = kb != null && kb.isEnabled() && kb.isAttackReduceALink()
                && !kb.isRaytraceSuspended() && link != null && link.isActive();
        if (attackReduceLink) {
            float progress = link.bufferProgress();
            result.add(new Content(Kind.ALINK, order(kb), "AntiKB · ALink", "Buffering velocity",
                    Math.round(progress * 100) + "%", progress, ItemStack.EMPTY, false));
        } else {
            var noxz = NoXZMode.INSTANCE;
            boolean noXzDelay = kb != null && kb.isEnabled() && kb.mode.is("NoXZ")
                    && noxz != null && noxz.isDelayActive();
            if (noXzDelay) {
                float progress = noxz.delayProgress();
                String detail = "Delaying velocity";
                result.add(new Content(Kind.ALINK, order(kb), "AntiKB · NoXZ", detail,
                        Math.round(progress * 100) + "%", progress, ItemStack.EMPTY, false));
            }
        }
        var block = BlockIn.INSTANCE;
        if (block != null && block.isEnabled()) {
            int filled = block.filledBlocks();
            result.add(new Content(Kind.BLOCKIN, order(block), "BlockIn", "Enclosure",
                    filled + " / 9", filled / 9f, ItemStack.EMPTY, false));
        }
        var bed = AutoProtectBed.INSTANCE;
        var defense = bed == null ? null : bed.statusCard();
        if (defense != null) {
            float progress = defense.total() <= 0 ? 0 : defense.placed() / (float) defense.total();
            String detail = defense.block().isEmpty() ? defense.phase()
                    : defense.phase() + " · " + defense.block();
            result.add(new Content(Kind.BEDDEFENDER, order(bed), "AutoProtectBed", detail,
                    defense.placed() + " / " + defense.total(), progress, ItemStack.EMPTY, defense.warning()));
        }
        var nuker = Nuker.INSTANCE;
        var digging = nuker == null ? null : nuker.statusCard();
        if (digging != null) result.add(new Content(Kind.NUKER, order(nuker), "Nuker",
                digging.name() + " · " + digging.time(), Math.round(digging.progress() * 100) + "%",
                digging.progress(), digging.block(), false));
        var grim = GrimDisabler.INSTANCE;
        var reach = grim == null ? null : grim.statusCard();
        if (reach != null) result.add(grim(reach, order(grim)));
        return result;
    }
    static Content grim(GrimDisabler.Status status, long order) {
        return new Content(Kind.GRIMDISABLER, order, "GrimDisabler",
                status.triggered() ? "Triggered · Distance from origin" : "Waiting for teleport",
                status.triggered() ? String.format(Locale.ROOT, "%.1f blocks", status.originDistance()) : "Waiting",
                -1, ItemStack.EMPTY, false);
    }
    static Content scaffold(ScaffoldCounterCard.Stock stock, long order) {
        return new Content(Kind.SCAFFOLD, order, "Scaffold", stock.total() == 0 ? "No blocks"
                : stock.hotbar() + " / " + stock.total() + " blocks", "", stock.hotbarFraction(),
                stock.block().copy(), stock.hotbar() <= 0, stock);
    }
    static Frame preview() {
        List<Content> contents = List.of(scaffold(ScaffoldCounterCard.stock(true), 1),
                new Content(Kind.ALINK, 3, "AntiKB · ALink", "Buffering velocity", "55%", .55f, ItemStack.EMPTY, false),
                new Content(Kind.BLOCKIN, 4, "BlockIn", "Enclosure", "6 / 9", 6 / 9f, ItemStack.EMPTY, false),
                new Content(Kind.BEDDEFENDER, 5, "AutoProtectBed", "Ready · wool", "12 / 30", .4f, ItemStack.EMPTY, false),
                new Content(Kind.NUKER, 6, "Nuker", "Stone · 0.8s", "42%", .42f, new ItemStack(Items.STONE), false),
                grim(new GrimDisabler.Status(true, 12.5), 7));
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < contents.size(); i++) rows.add(new Row(contents.get(i), ROW_HEIGHT * i, 1));
        return new Frame(rows, ROW_HEIGHT * rows.size(), 1);
    }
    public static void render(GuiGraphics graphics, HudRenderer.Widget widget) {
        if (frame.rows().isEmpty()) return;
        Renderer.render(graphics, canvas -> {
            var draw = new CanvasUiDraw(); draw.begin(canvas, graphics, false); draw.preparePanels();
            draw(draw, widget, frame);
        });
    }
    static void draw(UiDraw draw, HudRenderer.Widget widget, Frame frame) {
        if (frame.height() <= .001f || frame.visibility() <= .001f) return;
        var b = widget.bounds();
        try (var surface = draw.push()) {
            draw.translate(b.x(), b.y()); draw.scale(b.scale());
            draw.panel(0, 0, WIDTH, frame.height(), UiTheme.RADIUS, UiTheme.WINDOW, frame.visibility());
            draw.outline(.5f, .5f, WIDTH - 1, Math.max(0, frame.height() - 1), UiTheme.RADIUS, .5f,
                    UiTheme.alpha(UiTheme.GROUP_BORDER, .6f * frame.visibility()));
            for (Row row : frame.rows()) {
                float height = ROW_HEIGHT * row.visibility();
                try (var clip = draw.clip(1, row.y(), WIDTH - 2, height); var scope = draw.push()) {
                    draw.translate(0, row.y() + (height - ROW_HEIGHT) / 2); draw.opacity(row.visibility());
                    drawRow(draw, row.content(), row.counter());
                }
                if (row.y() > .5f) draw.rect(12, row.y(), WIDTH - 24, .5f,
                        UiTheme.alpha(UiTheme.GROUP_BORDER, row.visibility()));
            }
        }
    }
    private static void drawRow(UiDraw draw, Content content, ScaffoldCounterRoll.Frame counter) {
        int accent = content.warning() ? UiTheme.ORANGE : UiTheme.ACCENT;
        if (content.progress() >= 0) {
            HudProgressFill.draw(draw, 1, 1, WIDTH - 2, ROW_HEIGHT - 2,
                    content.progress(), accent);
        }
        if (!content.item().isEmpty()) draw.item(content.item(), 9, 12, 20);
        else if (content.kind() == Kind.BLOCKIN) {
            // Nine cells echo the enclosure count without the old crosshair ring.
            int filled = Math.round(content.progress() * 9);
            for (int i = 0; i < 9; i++) draw.rect(10 + i % 3 * 6, 14 + i / 3 * 6, 4, 4, 1,
                    i < filled ? accent : UiTheme.GROUP_BORDER);
        } else draw.categoryIcon(content.kind() == Kind.GRIMDISABLER || content.kind() == Kind.BEDDEFENDER ? Category.WORLD
                        : Category.COMBAT,
                19, 22, 14, accent);
        draw.textMid(content.title(), 37, 13, UiTheme.title(), UiTheme.TITLE);
        draw.textRightMid(content.metric(), WIDTH - 12, 13, UiTheme.small(), accent);
        String detail = content.detail();
        float available = WIDTH - 49;
        while (!detail.isEmpty() && UiTheme.small().width(detail) > available) {
            int end = detail.offsetByCodePoints(detail.length(), -1); detail = detail.substring(0, end);
        }
        int detailColor = content.warning() ? accent : UiTheme.LABEL;
        if (counter != null && (counter.total() > 0 || counter.roll() < 1))
            counter.draw(draw, 37, 28, available, UiTheme.small(), detailColor);
        else draw.textMid(detail, 37, 28, UiTheme.small(), detailColor);
    }
}
