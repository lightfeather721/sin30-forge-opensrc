package client.sin30.modules.impl.ghost;

import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.TextSetting;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.StringDecomposer;
import java.util.*;

/** Replaces the local account name at display time, leaving profiles and chat history intact. */
public final class NameProtect extends Module {
    public static NameProtect INSTANCE;
    public final TextSetting name = new TextSetting("Name", "Hidden") {
        @Override public void onChanged(String previous, String current) {
            if (NameProtect.this.isEnabled() && !Objects.equals(previous, current)) refreshChat();
        }
    };
    public NameProtect() { super("NameProtect", Category.GHOST); INSTANCE = this; }
    @Override protected void onEnable() { refreshChat(); }
    @Override protected void onDisable() { refreshChat(); }
    private static void refreshChat() {
        // Rebuild wrapped lines from the untouched original messages on every display-name change.
        if (mc != null && mc.gui != null && mc.gui.getChat() != null) mc.gui.getChat().rescaleChat();
    }
    private record Names(List<String> originals, String alias) { }
    private record Glyph(Style style, int codepoint) { }

    private static Names names() {
        var module = INSTANCE;
        if (module == null || !module.isEnabled() || mc == null) return null;
        Set<String> originals = new LinkedHashSet<>();
        if (mc.player != null && mc.player.getGameProfile() != null) originals.add(mc.player.getGameProfile().getName());
        if (mc.getUser() != null) originals.add(mc.getUser().getName());
        originals.removeIf(value -> value == null || value.isEmpty());
        if (originals.isEmpty()) return null;
        String alias = module.name.getValue();
        if (alias.isBlank()) alias = "Hidden";
        List<String> sorted = new ArrayList<>(originals);
        sorted.sort(Comparator.comparingInt(String::length).reversed());
        return new Names(sorted, alias);
    }

    private static String match(Names names, String text, int offset) {
        for (String name : names.originals) if (text.startsWith(name, offset)) return name;
        return null;
    }
    public static String protect(String text) {
        Names names = names();
        if (text == null || text.isEmpty() || names == null) return text;
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < text.length();) {
            // Make repeated measure/draw passes idempotent, including aliases containing the real name.
            String original = match(names, text, i);
            if (text.startsWith(names.alias, i) && (original == null || names.alias.length() >= original.length())) {
                result.append(names.alias); i += names.alias.length(); continue;
            }
            if (original != null) { result.append(names.alias); i += original.length(); }
            else result.append(text.charAt(i++));
        }
        String value = result.toString();
        return value.equals(text) ? text : value;
    }

    private static List<Glyph> rewrite(List<Glyph> glyphs, Names names) {
        StringBuilder raw = new StringBuilder();
        for (Glyph glyph : glyphs) raw.appendCodePoint(glyph.codepoint);
        String text = raw.toString();
        List<Glyph> result = new ArrayList<>();
        boolean changed = false;
        for (int offset = 0, index = 0; offset < text.length();) {
            String original = match(names, text, offset);
            if (text.startsWith(names.alias, offset) && (original == null || names.alias.length() >= original.length())) {
                int count = names.alias.codePointCount(0, names.alias.length());
                result.addAll(glyphs.subList(index, index + count));
                offset += names.alias.length(); index += count; continue;
            }
            if (original != null) {
                Style style = glyphs.get(index).style;
                names.alias.codePoints().forEach(cp -> result.add(new Glyph(style, cp)));
                offset += original.length(); index += original.codePointCount(0, original.length()); changed = true;
            } else {
                Glyph glyph = glyphs.get(index++); result.add(glyph); offset += Character.charCount(glyph.codepoint);
            }
        }
        return changed ? result : glyphs;
    }
    public static FormattedCharSequence protect(FormattedCharSequence sequence) {
        Names names = names();
        if (sequence == null || names == null) return sequence;
        List<Glyph> glyphs = new ArrayList<>();
        sequence.accept((index, style, cp) -> { glyphs.add(new Glyph(style, cp)); return true; });
        List<Glyph> replaced = rewrite(glyphs, names);
        if (replaced == glyphs) return sequence;
        return sink -> {
            int index = 0;
            for (Glyph glyph : replaced) {
                if (!sink.accept(index, glyph.style, glyph.codepoint)) return false;
                index += Character.charCount(glyph.codepoint);
            }
            return true;
        };
    }
    public static FormattedText protect(FormattedText text) {
        Names names = names();
        if (text == null || names == null) return text;
        List<Glyph> glyphs = new ArrayList<>();
        text.<Void>visit((style, run) -> {
            StringDecomposer.iterateFormatted(run, style, (index, glyphStyle, cp) -> {
                glyphs.add(new Glyph(glyphStyle, cp)); return true;
            });
            return Optional.empty();
        }, Style.EMPTY);
        List<Glyph> replaced = rewrite(glyphs, names);
        if (replaced == glyphs) return text;
        List<FormattedText> runs = new ArrayList<>();
        StringBuilder run = new StringBuilder(); Style style = Style.EMPTY;
        for (Glyph glyph : replaced) {
            if (!style.equals(glyph.style)) {
                if (!run.isEmpty()) runs.add(FormattedText.of(run.toString(), style));
                run.setLength(0); style = glyph.style;
            }
            run.appendCodePoint(glyph.codepoint);
        }
        if (!run.isEmpty()) runs.add(FormattedText.of(run.toString(), style));
        return FormattedText.composite(runs);
    }
}
