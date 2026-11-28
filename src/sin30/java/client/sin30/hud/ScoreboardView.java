package client.sin30.hud;

import client.sin30.modules.impl.ghost.NameProtect;
import client.sin30.render.Fonts;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Score;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.ToDoubleFunction;

/** Styled sidebar data and geometry, independent of the rendering backend. */
public final class ScoreboardView {
    public record TextStyle(int color, boolean bold, boolean italic, boolean underline, boolean strike) {
        static TextStyle from(Style style) {
            return new TextStyle(style.getColor() == null ? 0xFFFFFFFF : 0xFF000000 | style.getColor().getValue(),
                    style.isBold(), style.isItalic(), style.isUnderlined(), style.isStrikethrough());
        }
    }
    public record Run(String text, TextStyle style) { }
    public record Row(List<Run> label, List<Run> score) { }
    public record Board(List<Run> title, List<Row> rows) { }
    public record Placed(Run run, float x, float y, float width) { }
    public record Layout(float width, float height, float lineHeight, List<Placed> text) { }
    private ScoreboardView() { }

    public static List<Run> runs(Component component) {
        List<Run> result = new ArrayList<>();
        NameProtect.protect(component.getVisualOrderText()).accept((index, style, codepoint) -> {
            // Resource-pack icons absent from both bundled fonts must not become tofu boxes.
            if (!Fonts.canDisplayCodePoint("GoogleSans.ttf", codepoint)) return true;
            var format = TextStyle.from(style);
            String value = new String(Character.toChars(codepoint));
            if (!result.isEmpty() && result.get(result.size() - 1).style.equals(format)) {
                var previous = result.remove(result.size() - 1);
                result.add(new Run(previous.text + value, format));
            } else result.add(new Run(value, format));
            return true;
        });
        return List.copyOf(result);
    }

    public static Board snapshot(Objective objective, boolean replaceBranding) {
        if (objective == null) return new Board(List.of(), List.of());
        var board = objective.getScoreboard();
        var scores = board.getPlayerScores(objective).stream()
                .filter(score -> score.getOwner() != null && !score.getOwner().startsWith("#"))
                .sorted(Score.SCORE_COMPARATOR.reversed()).limit(15).toList();
        List<Row> rows = new ArrayList<>();
        for (var score : scores) {
            var label = PlayerTeam.formatNameForTeam(board.getPlayersTeam(score.getOwner()), Component.literal(score.getOwner()));
            rows.add(new Row(runs(replace(label, replaceBranding)),
                    runs(Component.literal(Integer.toString(score.getScore())).withStyle(ChatFormatting.RED))));
        }
        return new Board(runs(replace(objective.getDisplayName(), replaceBranding)), List.copyOf(rows));
    }

    public static Component replace(Component text, boolean enabled) {
        if (!enabled) return text;
        String clean = text.getString().trim().toLowerCase(Locale.ROOT);
        boolean serverLine = clean.contains("hypixel") || clean.contains("heypixel") || clean.contains("bjd") || clean.contains("布吉岛")
                || clean.startsWith("www.") || clean.matches(".*[a-z0-9-]+\\.(net|com|cn|org|gg|io).*" )
                || clean.matches(".*\\b(?:\\d{1,3}\\.){3}\\d{1,3}.*");
        if (!serverLine) return text;
        // Server lines often keep their color in a child, rather than the root component.
        final Style[] first = {text.getStyle()};
        text.getVisualOrderText().accept((index, style, cp) -> { first[0] = style; return false; });
        return Component.literal("sin30°").withStyle(first[0]);
    }

    public static Layout layout(Board board, ToDoubleFunction<Run> measure, float lineHeight) {
        float width = width(board.title, measure);
        for (var row : board.rows) width = Math.max(width, width(row.label, measure) + 8 + width(row.score, measure));
        List<Placed> text = new ArrayList<>();
        place(text, board.title, 6 + (width - width(board.title, measure)) / 2, 4, measure);
        float y = 4 + lineHeight;
        for (var row : board.rows) {
            place(text, row.label, 6, y, measure);
            place(text, row.score, 6 + width - width(row.score, measure), y, measure);
            y += lineHeight;
        }
        return new Layout(width + 12, (board.rows.size() + 1) * lineHeight + 8, lineHeight, List.copyOf(text));
    }
    private static float width(List<Run> runs, ToDoubleFunction<Run> measure) {
        return (float) runs.stream().mapToDouble(measure).sum();
    }
    private static void place(List<Placed> output, List<Run> runs, float x, float y, ToDoubleFunction<Run> measure) {
        for (var run : runs) { float w = (float) measure.applyAsDouble(run); output.add(new Placed(run, x, y, w)); x += w; }
    }

    public static Board preview() {
        var title = Component.literal("积分板 / Scoreboard").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        return new Board(runs(title), List.of(
                new Row(runs(Component.literal("时间: ").withStyle(ChatFormatting.AQUA).append(
                        Component.literal("12:48").withStyle(ChatFormatting.WHITE))), runs(Component.literal("3").withStyle(ChatFormatting.RED))),
                new Row(runs(Component.literal("金币: ").withStyle(ChatFormatting.YELLOW).append(
                        Component.literal("1,280").withStyle(s -> s.withColor(0xFF986A)))), runs(Component.literal("2").withStyle(ChatFormatting.RED))),
                new Row(runs(Component.literal("队伍: ").withStyle(ChatFormatting.WHITE).append(
                        Component.literal("红队 ✓").withStyle(ChatFormatting.RED))), runs(Component.literal("1").withStyle(ChatFormatting.RED))),
                new Row(runs(Component.literal("sin30°").withStyle(ChatFormatting.YELLOW)), runs(Component.literal("0").withStyle(ChatFormatting.RED)))));
    }
}
