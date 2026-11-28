package client.sin30.gui.click;

import client.sin30.hud.HudLayout;
import client.sin30.hud.HudRenderer;
import client.sin30.render.Renderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Player effects share the gameplay/editor bounds and the existing HUD material. */
public final class PotionEffectsCard {
    private static final float MIN_WIDTH = 180, HEADER = 26, ROW = 26, BOTTOM = 5;
    private static final float ROW_TEXT_X = 10, ROW_TEXT_GAP = 14, ROW_RIGHT_PAD = 10;
    private static final String[] LEVELS = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
    public record Entry(MobEffect effect, String name, String duration, int remainingTicks, int totalTicks) {
        public Entry(MobEffect effect, String name, String duration) {
            this(effect, name, duration, -1, -1);
        }

        public float durationProgress() {
            if (totalTicks < 0) return 1.0f;
            return Math.max(0.0f, Math.min(1.0f, remainingTicks / (float) Math.max(1, totalTicks)));
        }
    }
    record Row(Entry entry, float y, float visibility) { }
    record Frame(List<Row> rows, float width, float height, float visibility) { }
    private record DurationState(int lastTicks, int totalTicks, int amplifier) { }

    static final class Animation {
        private final Map<MobEffect, CardTransition<Entry>> transitions = new IdentityHashMap<>();

        Frame sample(List<Entry> contents, Object session, long now) {
            Map<MobEffect, Entry> next = new IdentityHashMap<>();
            for (Entry entry : contents) {
                next.put(entry.effect(), entry);
                transitions.computeIfAbsent(entry.effect(), ignored -> new CardTransition<>());
            }
            var effects = java.util.Collections.newSetFromMap(new IdentityHashMap<MobEffect, Boolean>());
            effects.addAll(next.keySet());
            effects.addAll(new ArrayList<>(transitions.keySet()));

            List<CardTransition.Frame<Entry>> active = new ArrayList<>();
            for (MobEffect effect : effects) {
                CardTransition.Frame<Entry> item = transitions.get(effect).sample(next.get(effect), session, now);
                if (item != null && item.visibility() > .001f) active.add(item);
            }
            active.sort(Comparator.comparing(item -> BuiltInRegistries.MOB_EFFECT.getKey(item.content().effect()).toString()));

            List<Row> rows = new ArrayList<>(active.size());
            float y = 0, width = MIN_WIDTH, visibility = 0;
            for (CardTransition.Frame<Entry> item : active) {
                float rowVisibility = Math.max(0, Math.min(1, item.visibility()));
                rows.add(new Row(item.content(), y, rowVisibility));
                y += ROW * rowVisibility;
                width = Math.max(width, rowWidth(item.content()));
                visibility = Math.max(visibility, rowVisibility);
            }
            return new Frame(List.copyOf(rows), width, rows.isEmpty() ? 1 : HEADER + y + BOTTOM, visibility);
        }

        void clear() { transitions.values().forEach(CardTransition::clear); transitions.clear(); }
    }

    private static List<Entry> entries = List.of();
    private static HudLayout.Size liveSize = new HudLayout.Size(MIN_WIDTH, 1);
    private static LocalPlayer player;
    private static int tick = Integer.MIN_VALUE;
    private static final Map<MobEffect, DurationState> durationStates = new IdentityHashMap<>();
    private static final Animation animation = new Animation();
    private static Frame frame = new Frame(List.of(), MIN_WIDTH, 1, 0);

    private PotionEffectsCard() { }

    public static HudLayout.Size size() { return measure(preview()); }
    public static HudLayout.Size liveSize() { return liveSize; }
    public static boolean visible() { return !entries.isEmpty() || frame.visibility() > .001f; }

    /** Translate, sort and measure once per game tick rather than once per rendered frame. */
    public static void prepare() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null || mc.options.renderDebug) {
            reset(); return;
        }
        if (player != mc.player) {
            player = mc.player; tick = Integer.MIN_VALUE; animation.clear(); durationStates.clear();
        }
        if (tick != player.tickCount) {
            tick = player.tickCount;
            entries = collect(player.getActiveEffects());
        }
        frame = animation.sample(entries, player, System.nanoTime());
        liveSize = new HudLayout.Size(frame.width(), frame.height());
    }

    public static void reset() {
        player = null; tick = Integer.MIN_VALUE; entries = List.of();
        durationStates.clear(); liveSize = new HudLayout.Size(MIN_WIDTH, 1);
        animation.clear(); frame = new Frame(List.of(), MIN_WIDTH, 1, 0);
    }

    static List<Entry> collect(Collection<MobEffectInstance> effects) {
        List<Entry> rows = new ArrayList<>(effects.size());
        var activeEffects = java.util.Collections.newSetFromMap(new IdentityHashMap<MobEffect, Boolean>());
        for (MobEffectInstance instance : effects) {
            if (!instance.isInfiniteDuration() && instance.getDuration() <= 0) continue;
            MobEffect effect = instance.getEffect();
            activeEffects.add(effect);
            long level = (long) instance.getAmplifier() + 1;
            String rank = level >= 1 && level <= LEVELS.length ? LEVELS[(int) level - 1] : Long.toString(level);
            int remainingTicks = instance.isInfiniteDuration() ? -1 : Math.max(0, instance.getDuration());
            int totalTicks = instance.isInfiniteDuration()
                    ? -1 : observedTotal(effect, remainingTicks, instance.getAmplifier());
            rows.add(new Entry(effect,
                    Component.translatable(effect.getDescriptionId()).getString() + " " + rank,
                    duration(instance.getDuration(), instance.isInfiniteDuration()), remainingTicks, totalTicks));
        }
        durationStates.keySet().removeIf(effect -> !activeEffects.contains(effect));
        // Registry order stays stable as timers tick, and includes vanilla and modded effects.
        rows.sort(Comparator.comparing(row -> BuiltInRegistries.MOB_EFFECT.getKey(row.effect()).toString()));
        return List.copyOf(rows);
    }

    private static int observedTotal(MobEffect effect, int remainingTicks, int amplifier) {
        DurationState previous = durationStates.get(effect);
        boolean restarted = previous == null
                || previous.amplifier() != amplifier
                || remainingTicks > previous.lastTicks();
        int total = restarted ? remainingTicks : previous.totalTicks();
        total = Math.max(1, total);
        durationStates.put(effect, new DurationState(remainingTicks, total, amplifier));
        return total;
    }

    static String duration(int ticks, boolean infinite) {
        if (infinite) return "∞";
        long seconds = (Math.max(0L, ticks) + 19) / 20;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    static HudLayout.Size measure(List<Entry> rows) {
        float width = MIN_WIDTH;
        for (Entry row : rows) width = Math.max(width,
                38 + UiTheme.label().width(row.name()) + 14 + UiTheme.small().width(row.duration()) + 10);
        return new HudLayout.Size(width, rows.isEmpty() ? 1 : HEADER + rows.size() * ROW + BOTTOM);
    }

    public static List<Entry> preview() {
        return List.of(new Entry(MobEffects.MOVEMENT_SPEED, "Speed II", "1:24", 1680, 2400),
                new Entry(MobEffects.FIRE_RESISTANCE, "Fire Resistance I", "2:10", 2600, 4000),
                new Entry(MobEffects.DIG_SPEED, "Haste I", "0:46", 920, 1600));
    }

    public static void render(GuiGraphics graphics, HudRenderer.Widget widget) {
        if (frame.rows().isEmpty() || frame.visibility() <= .001f) return;
        Renderer.render(graphics, canvas -> {
            var draw = new CanvasUiDraw(); draw.begin(canvas, graphics, false); draw.preparePanels();
            draw(draw, widget, frame);
        });
    }

    static void draw(UiDraw draw, HudRenderer.Widget widget, List<Entry> rows) {
        List<Row> animated = new ArrayList<>(rows.size());
        float y = 0;
        for (Entry row : rows) { animated.add(new Row(row, y, 1)); y += ROW; }
        draw(draw, widget, new Frame(List.copyOf(animated), measure(rows).width(), measure(rows).height(), 1));
    }

    static void draw(UiDraw draw, HudRenderer.Widget widget, Frame state) {
        if (state.rows().isEmpty() || state.visibility() <= .001f) return;
        var bounds = widget.bounds();
        float width = state.width(), height = state.height();
        try (var scope = draw.push()) {
            draw.translate(bounds.x(), bounds.y()); draw.scale(bounds.scale());
            draw.panel(0, 0, width, height, UiTheme.RADIUS, UiTheme.WINDOW, state.visibility());
            draw.outline(.5f, .5f, width - 1, height - 1, UiTheme.RADIUS, .5f,
                    UiTheme.alpha(UiTheme.GROUP_BORDER, .6f * state.visibility()));
            draw.rect(0, 7, 2, 12, 1, UiTheme.ACCENT);
            draw.textMid("Potion Effects", 10, HEADER / 2, UiTheme.title(), UiTheme.TITLE);
            draw.textRightMid(Integer.toString(state.rows().size()), width - 10, HEADER / 2,
                    UiTheme.small(), UiTheme.MUTED);
            draw.rect(10, HEADER - 1, width - 20, .5f, UiTheme.GROUP_BORDER);
            for (Row row : state.rows()) {
                float rowVisibility = row.visibility();
                float y = HEADER + row.y();
                float rowHeight = ROW * rowVisibility;
                try (var clip = draw.clip(1, y, width - 2, rowHeight); var rowScope = draw.push()) {
                    draw.translate((1 - rowVisibility) * -10, y + (rowHeight - ROW) * .5f);
                    draw.opacity(rowVisibility);
                    float progress = row.entry().durationProgress();
                    drawPotionDurationLiquid(draw, width, progress);
                    draw.textMid(row.entry().name(), ROW_TEXT_X, ROW / 2, UiTheme.label(), UiTheme.LABEL);
                    draw.textRightMid(row.entry().duration(), width - ROW_RIGHT_PAD, ROW / 2,
                            UiTheme.small(), UiTheme.FIELD_TEXT_HOVER);
                }
            }
        }
    }

    private static float rowWidth(Entry row) {
        return ROW_TEXT_X + UiTheme.label().width(row.name()) + ROW_TEXT_GAP
                + UiTheme.small().width(row.duration()) + ROW_RIGHT_PAD;
    }

    static float durationBoundary(float ratio, float width) {
        float value = Math.max(0.0f, Math.min(1.0f, ratio));
        return 1.0f + value * Math.max(0.0f, width - 2.0f);
    }

    private static void drawPotionDurationLiquid(UiDraw draw, float width, float ratio) {
        float boundary = durationBoundary(ratio, width);
        float top = 1.0f;
        float bottom = ROW - 1.0f;
        float rowHeight = 1.25f;
        int liquidTop = UiTheme.mix(UiTheme.ACCENT, 0xFFFFA09A, 0.18f);
        int liquidBottom = UiTheme.mix(UiTheme.ACCENT_DIM, 0xFF7A2527, 0.16f);
        try (var clip = draw.clip(1.0f, 1.0f, width - 2.0f, ROW - 2.0f)) {
            for (float y = top; y < bottom; y += rowHeight) {
                float normalizedY = (y - top) / (bottom - top);
                float fillWidth = boundary - 1.0f;
                if (fillWidth > 0.0f) {
                    int liquid = UiTheme.mix(liquidTop, liquidBottom, normalizedY);
                    draw.rect(1.0f, y, fillWidth, Math.min(rowHeight + 0.25f, bottom - y), 0.0f,
                            UiTheme.alpha(liquid, 0.18f + normalizedY * 0.12f));
                }
            }
        }
    }
}
