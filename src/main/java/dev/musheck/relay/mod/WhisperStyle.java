package dev.musheck.relay.mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/**
 * 2b2t whisper formatting: {@code Name whispers: text} and {@code to Name: text}. The styles are
 * copied from real 2b2t whispers when seen, so relay messages look the same.
 */
public final class WhisperStyle {
    private WhisperStyle() {}

    public static final Pattern INCOMING = Pattern.compile("^([A-Za-z0-9_]{3,16}) whispers: (.*)$", Pattern.DOTALL);
    public static final Pattern OUTGOING = Pattern.compile("^to ([A-Za-z0-9_]{3,16}): (.*)$", Pattern.DOTALL);

    /** Style of the prefix part ("Name whispers: " / "to Name: ") and of the message text. */
    public static final class Saved {
        public int prefixColor = 0xFF55FF;
        public boolean prefixBold, prefixItalic;
        public int textColor = 0xFF55FF;
        public boolean textBold, textItalic;

        Style prefix() {
            return Style.EMPTY.withColor(TextColor.fromRgb(prefixColor)).withBold(prefixBold).withItalic(prefixItalic);
        }

        Style text() {
            return Style.EMPTY.withColor(TextColor.fromRgb(textColor)).withBold(textBold).withItalic(textItalic);
        }
    }

    /** Captures the styles of a real whisper line, or null if the line is not one. */
    public static Saved capture(Component message, Pattern pattern) {
        String plain = message.getString();
        Matcher m = pattern.matcher(plain);
        if (!m.matches()) return null;
        int textStart = m.start(2);
        List<int[]> offsets = new ArrayList<>();
        List<Style> styles = new ArrayList<>();
        int[] pos = {0};
        //? if >=26.4 {
        /*message.visitUnbounded((style, text) -> {
        *///?} else
        message.visit((style, text) -> {
            offsets.add(new int[] {pos[0], pos[0] + text.length()});
            styles.add(style);
            pos[0] += text.length();
            return Optional.empty();
        }, Style.EMPTY);
        Saved s = new Saved();
        Style p = styleAt(offsets, styles, 0);
        Style t = styleAt(offsets, styles, Math.min(textStart, Math.max(0, plain.length() - 1)));
        s.prefixColor = p.getColor() == null ? 0xFFFFFF : p.getColor().getValue();
        s.prefixBold = p.isBold();
        s.prefixItalic = p.isItalic();
        s.textColor = t.getColor() == null ? 0xFFFFFF : t.getColor().getValue();
        s.textBold = t.isBold();
        s.textItalic = t.isItalic();
        return s;
    }

    private static Style styleAt(List<int[]> offsets, List<Style> styles, int index) {
        for (int i = 0; i < offsets.size(); i++) {
            if (index >= offsets.get(i)[0] && index < offsets.get(i)[1]) return styles.get(i);
        }
        return Style.EMPTY;
    }

    private static MutableComponent icon(String icon, String hover) {
        return Component.literal(icon + " ")
                .withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA).withHoverEvent(hoverText(hover)));
    }

    private static HoverEvent hoverText(String text) {
        //? if >=1.21.5 {
        return new HoverEvent.ShowText(Component.literal(text));
        //?} else
        /*return new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(text));*/
    }

    static Component incoming(Saved style, String icon, String name, String text, String warning) {
        String hover = "Received through 2B2T Relay (end-to-end encrypted)" + (warning == null ? "" : "\n⚠ " + warning);
        return Component.empty()
                .append(icon(icon, hover))
                .append(Component.literal(name + " whispers: ").withStyle(style.prefix()))
                .append(Component.literal(text).withStyle(style.text()));
    }

    static Component outgoing(Saved style, String icon, String name, String text) {
        return Component.empty()
                .append(icon(icon, "Sent through 2B2T Relay (end-to-end encrypted)"))
                .append(Component.literal("to " + name + ": ").withStyle(style.prefix()))
                .append(Component.literal(text).withStyle(style.text()));
    }

    static Component notice(String text) {
        return Component.literal("[Relay] ").withStyle(ChatFormatting.DARK_AQUA)
                .append(Component.literal(text).withStyle(ChatFormatting.GRAY));
    }
}
