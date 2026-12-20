package link.botwmcs.ltsxcore.client.chat;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.util.ARGB;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Coordinates are Minecraft GUI pixels. Painting and hit testing share the same rectangles. */
final class Tui {
    static int color(ChatFormatting c) {
        return ARGB.opaque(java.util.Objects.requireNonNull(c.getColor()));
    }
    static final int WHITE = color(ChatFormatting.WHITE);
    static final int BLACK = color(ChatFormatting.BLACK);
    static final int GRAY = color(ChatFormatting.GRAY);
    static final int DARK_GRAY = color(ChatFormatting.DARK_GRAY);
    static final int YELLOW = color(ChatFormatting.YELLOW);
    static final int GOLD = color(ChatFormatting.GOLD);
    static final int BAND = 17;
    static final int GAP = 5;

    record Rect(int x, int y, int w, int h) {
        static final Rect NONE = new Rect(0, 0, 0, 0);
        int right() { return x + w; }
        int end() { return y + h; }
        boolean contains(double mx, double my) {
            return x <= mx && mx < right() && y <= my && my < end();
        }
        void paint(GuiGraphicsExtractor g, int color) {
            if (w > 0 && h > 0) g.fill(x, y, right(), end(), color);
        }
    }

    record Hit(String id, Rect bounds, Runnable action) {}
    static final class Actions {
        private final List<Hit> hits = new ArrayList<>();
        void clear() { hits.clear(); }
        Hit find(String id) {
            return hits.stream().filter(h -> h.id().equals(id)).findFirst().orElse(null);
        }
        boolean click(double x, double y) {
            for (Hit hit : hits) {
                if (hit.bounds.contains(x, y)) {
                    hit.action.run();
                    return true;
                }
            }
            return false;
        }
    }

    private final Actions actions;
    final GuiGraphicsExtractor g;
    final Font font;
    final int mx, my;
    private final float opacity;

    Tui(Actions actions, GuiGraphicsExtractor g, Font font, int mx, int my) {
        this(actions, g, font, mx, my, 1.0F);
        actions.clear();
    }

    static Tui hud(GuiGraphicsExtractor g, Font font, float opacity) {
        return new Tui(null, g, font, Integer.MIN_VALUE, Integer.MIN_VALUE, opacity);
    }

    boolean interactive() { return actions != null; }
    float opacity() { return opacity; }
    int tint(int argb) { return ARGB.multiplyAlpha(argb, opacity); }

    private Tui(Actions actions, GuiGraphicsExtractor g, Font font, int mx, int my, float opacity) {
        this.actions = actions;
        this.opacity = opacity;
        this.g = g;
        this.font = font;
        this.mx = mx;
        this.my = my;
    }

    void label(int x, int y, String text, int color) {
        g.text(font, Component.literal(text), x, y, tint(color));
    }

    int measure(String label) { return Badge.width(font, label); }

    int button(int x, int centerY, String label, boolean selected, Runnable callback) {
        return badge(label, x, centerY, measure(label), label, selected ? Badge.SELECTED : Badge.NORMAL, callback);
    }

    int badge(String id, int x, int centerY, int width, String label, Badge.Paint paint, Runnable callback) {
        int h = font.lineHeight + 2;
        Rect box = new Rect(x, centerY - h / 2, width, h);
        Badge.draw(g, font, box, label, paint, box.contains(mx, my), opacity);
        if (interactive()) actions.hits.add(new Hit(id, box, callback));
        return box.right() + GAP;
    }

    int rightButton(int right, int cy, String label, boolean selected, Runnable callback) {
        int x = right - measure(label);
        button(x, cy, label, selected, callback);
        return x - GAP;
    }
}
