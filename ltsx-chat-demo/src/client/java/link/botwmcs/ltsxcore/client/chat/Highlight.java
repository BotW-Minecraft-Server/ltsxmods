package link.botwmcs.ltsxcore.client.chat;

import java.util.Objects;
import net.minecraft.ChatFormatting;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;

import static link.botwmcs.ltsxcore.client.chat.Tui.color;

/** A message carries one immutable start time. A redraw, resize or channel change never restarts it. */
record Highlight(Mode mode, ChatFormatting target, long started, int flashes) {
    enum Mode { NONE, SOLID, REMINDER }
    enum Urgency {
        URGENT(1), CRITICAL(3);
        final int defaultFlashes;
        Urgency(int defaultFlashes) { this.defaultFlashes = defaultFlashes; }
    }

    static final long WHITE_MS = 55;
    static final long DECAY_MS = 185;
    static final long PERIOD_MS = 450;
    static final Highlight NONE = new Highlight(Mode.NONE, ChatFormatting.BLACK, 0, 0);

    Highlight {
        Objects.requireNonNull(mode);
        if (!target.isColor()) throw new IllegalArgumentException("Expected a Minecraft formatting color");
        if (flashes < 0) throw new IllegalArgumentException("Negative flash count");
    }

    static Highlight solid(ChatFormatting color) {
        return new Highlight(Mode.SOLID, color, 0, 0);
    }

    static Highlight reminder(ChatFormatting color, int flashes) {
        return reminder(color, flashes, Util.getMillis());
    }

    static Highlight reminder(ChatFormatting color, int flashes, long start) {
        return flashes == 0 ? solid(color) : new Highlight(Mode.REMINDER, color, start, flashes);
    }

    boolean active() { return mode != Mode.NONE; }

    /** Composite white last, over the background, glyphs, shadow and inline badges together. */
    int whiteAlpha(long now) {
        long elapsed = now - started;
        if (mode != Mode.REMINDER || elapsed < 0 || elapsed / PERIOD_MS >= flashes) return 0;
        long t = elapsed % PERIOD_MS - WHITE_MS;
        if (t <= 0) return 255;
        if (t >= DECAY_MS) return 0;
        return (int)Math.round(255 * Math.exp(-6.5 * t / DECAY_MS));
    }

    int foreground() {
        if (!active()) return Tui.WHITE;
        int c = color(target);
        double luminance = 0.2126 * linear(ARGB.red(c)) + 0.7152 * linear(ARGB.green(c))
                + 0.0722 * linear(ARGB.blue(c));
        return luminance >= 0.1791287847 ? Tui.BLACK : Tui.WHITE;
    }

    private static double linear(int channel) {
        double c = channel / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
