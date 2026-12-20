package link.botwmcs.ltsxcore.client.chat;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import static link.botwmcs.ltsxcore.client.chat.Tui.*;

/** Vanilla port of BadgeComponentElement. The four corner pixels intentionally stay empty. */
final class Badge {
    private Badge() {}

    record Paint(int outline, int fill, int ink) {}
    // Muted colors are local to controls. Message highlights keep their ChatFormatting colors.
    static final int SKY = 0xFF9EC3D6;
    static final int SAGE = 0xFFA2C7B0;
    static final int SAND = 0xFFDAC098;
    static final int LILAC = 0xFFC2B1D9;
    static final Paint NORMAL = new Paint(0xFF76828D, 0xF035404A, 0xFFF1F4F6);
    static final Paint SELECTED = new Paint(0xFFD7E7EC, SKY, 0xFF152832);
    static final Paint YES = new Paint(0xFF385746, 0xFF9BC3A8, 0xFF142D22);
    static final Paint NO = new Paint(0xFF6F4045, 0xFFD69B99, 0xFF351C22);

    static Paint tab(int accent, boolean selected) {
        return selected ? new Paint(0xFFEDF3F5, accent, 0xFF16222B)
                : new Paint(ARGB.scaleRGB(accent, 0.78F), 0xEB222A33, accent);
    }

    static int width(Font font, String text) {
        return Math.max(6, font.width(text) + 2) + 1;
    }

    static void draw(GuiGraphicsExtractor g, Font font, Rect box, String label,
                     Paint paint, boolean hovered, float opacity) {
        int x = box.x();
        int y = box.y() + 1;
        int width = box.w() - 1;
        int h = font.lineHeight;
        if (width < 2) return;
        int outline = ARGB.multiplyAlpha(hovered ? WHITE : paint.outline, opacity);
        int fill = ARGB.multiplyAlpha(hovered ? ARGB.scaleRGB(paint.fill, 1.13F) : paint.fill, opacity);
        int ink = ARGB.multiplyAlpha(paint.ink, opacity);
        g.fill(x + 1, y - 1, x + width, y, outline);
        g.fill(x, y, x + 1, y + h, outline);
        g.fill(x + 1, y + h, x + width, y + h + 1, outline);
        g.fill(x + width, y, x + width + 1, y + h, outline);
        g.fill(x + 1, y, x + width, y + h, fill);
        int space = width - 1;
        if (font.width(label) > space) {
            String suffix = "…";
            if (font.width(suffix) > space) return;
            label = font.plainSubstrByWidth(label, space - font.width(suffix)) + suffix;
        }
        int sx = x + 1 + (width - font.width(label)) / 2;
        g.text(font, Component.literal(label), sx, y + 1, ink, false);
    }
}
