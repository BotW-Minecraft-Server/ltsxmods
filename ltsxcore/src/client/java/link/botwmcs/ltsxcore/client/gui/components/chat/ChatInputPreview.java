package link.botwmcs.ltsxcore.client.gui.components.chat;

import java.util.ArrayList;
import java.util.List;
import link.botwmcs.ltsxcore.api.chat.LtsxChatFormatting.ParsedInput;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/** A single unwrapped line. It never participates in chat history, hit testing or narration. */
public final class ChatInputPreview {
    private static final int PADDING = 4;
    private static final Style CODE = Style.EMPTY.withColor(0x84D7FF);
    private final ParsedInput parsed;
    private final @Nullable ChatTextLayout layout;
    private final int[] advances;

    public ChatInputPreview(ParsedInput parsed, Font font, int lineHeight, int baseline) {
        this.parsed = parsed;
        boolean visible = parsed.tokens().stream().anyMatch(token -> token.escaped())
                || parsed.text().spans().stream().anyMatch(span -> span.background() != null
                        || !span.content().getStyle().isEmpty());
        if (!visible) {
            layout = null;
            advances = new int[0];
            return;
        }

        var backgrounds = new ChatTextLayout.Backgrounds();
        var row = backgrounds.measure(backgrounds.mark(parsed.text()).getVisualOrderText(), font);
        layout = new ChatTextLayout(List.of(row), lineHeight, baseline);

        // Measure logical prefixes once, including bold advances and supplementary characters.
        advances = new int[parsed.visibleOffset(parsed.source().length()) + 1];
        int offset = 0;
        float width = 0;
        for (var span : parsed.text().spans()) {
            String text = span.content().getString();
            for (int i = 0; i < text.length();) {
                int cp = text.codePointAt(i);
                width += font.getSplitter().stringWidth(FormattedCharSequence.codepoint(cp, span.content().getStyle()));
                i += Character.charCount(cp);
                offset += Character.charCount(cp);
                advances[offset] = Mth.ceil(width);
            }
        }
    }

    public ParsedInput parsed() {
        return parsed;
    }

    public int height() {
        return layout == null ? 0 : layout.height();
    }

    /** EditBox asks separately for the portions before and after the cursor, after horizontal scrolling. */
    public @Nullable FormattedCharSequence highlight(String slice, int offset) {
        if (parsed.tokens().isEmpty()) return null;
        var parts = new ArrayList<FormattedCharSequence>();
        int pos = 0;
        for (var token : parsed.tokens()) {
            int start = Math.max(0, token.start() - offset);
            int end = Math.min(slice.length(), token.end() - offset);
            if (start >= end) continue;
            if (pos < start) parts.add(FormattedCharSequence.forward(slice.substring(pos, start), Style.EMPTY));
            parts.add(FormattedCharSequence.forward(slice.substring(start, end), CODE));
            pos = end;
        }
        if (pos < slice.length()) parts.add(FormattedCharSequence.forward(slice.substring(pos), Style.EMPTY));
        return FormattedCharSequence.composite(parts);
    }

    public void draw(GuiGraphicsExtractor graphics, int bottom, float width, float scale, int cursor, float reveal) {
        if (layout == null) return;
        int lineWidth = Math.round(width / scale);
        int viewport = Math.max(1, lineWidth - 2 * PADDING);
        int caret = advances[parsed.visibleOffset(cursor)];
        int scroll = Mth.clamp(caret - viewport / 2, 0, Math.max(0, layout.lastLineWidth() - viewport));
        // Slide the whole row behind the top edge of the input without scaling its glyphs.
        if (reveal < 1) graphics.enableScissor(0, 0, graphics.guiWidth(), bottom);
        graphics.pose().pushMatrix();
        try {
            graphics.pose().translate(0, bottom).scale(scale, scale).translate(0, -layout.height() * reveal);
            graphics.fill(0, 0, lineWidth, layout.height(), 0xFF000000);
            // Vanilla underlines and shadows extend into the two pixels above the input glyphs.
            graphics.enableScissor(PADDING - 1, 0, PADDING + viewport + 2, layout.height() + 2);
            try {
                graphics.pose().translate(PADDING - scroll, 0);
                layout.renderBackground(graphics, 1);
                layout.captureClickableText(graphics.textRenderer(GuiGraphicsExtractor.HoveredTextEffects.NONE));
            } finally {
                graphics.disableScissor();
            }
        } finally {
            graphics.pose().popMatrix();
            if (reveal < 1) graphics.disableScissor();
        }
    }
}
