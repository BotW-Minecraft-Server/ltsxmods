package link.botwmcs.ltsxcore.client.gui.components.chat;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import link.botwmcs.ltsxcore.api.chat.LtsxChatText;
import link.botwmcs.ltsxcore.client.api.chat.ChatLayoutContext;
import link.botwmcs.ltsxcore.client.api.chat.ChatLineLayout;
import link.botwmcs.ltsxcore.client.api.chat.ChatRenderContext;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

public record ChatTextLayout(List<Row> rows, int lineHeight, int baselineOffset) implements ChatLineLayout {
    record Row(FormattedCharSequence text, List<Band> bands, int width) {}
    record Band(int left, int right, int color) {}

    public static ChatLineLayout create(ChatLayoutContext context, Component content, @Nullable LtsxChatText rich,
                                        UnaryOperator<Component> decorate) {
        var backgrounds = new Backgrounds();
        Component display = content;
        if (rich != null && context.chatColors()) display = decorate.apply(backgrounds.mark(rich));
        var message = new GuiMessage(0, display, null, GuiMessageSource.SYSTEM_CLIENT, context.tag());
        var rows = message.splitLines(context.font(), context.width()).stream()
                .map(row -> backgrounds.measure(row, context.font())).toList();
        return new ChatTextLayout(rows, context.lineHeight(), context.baselineOffset());
    }

    @Override public int height() {
        return rows.size() * lineHeight;
    }

    @Override public int lastLineWidth() { return rows.getLast().width(); }

    @Override public void renderBackground(GuiGraphicsExtractor graphics, float opacity) {
        int top = 0;
        for (Row row : rows) {
            for (Band band : row.bands) {
                graphics.fill(band.left, top, band.right, top + lineHeight, ARGB.color(opacity, band.color));
            }
            top += lineHeight;
        }
    }

    @Override public void render(ChatRenderContext context) {
        captureClickableText(context.text());
    }

    @Override public void captureClickableText(ActiveTextCollector output) {
        int y = lineHeight - baselineOffset;
        for (Row row : rows) {
            output.accept(0, y, row.text);
            y += lineHeight;
        }
    }

    // Style has no background field. Carry a private, per-layout identity through vanilla's
    // wrapping and bidi reordering, restoring the real insertion before painting or hit testing.
    static final class Backgrounds {
        private record Mark(int color, String insertion) {}
        private final Map<String, Mark> marks = new IdentityHashMap<>();

        Component mark(LtsxChatText rich) {
            var result = Component.empty();
            for (var span : rich.spans()) {
                if (span.background() == null) {
                    result.append(span.content());
                    continue;
                }
                for (var part : span.content().toFlatList()) {
                    String key = "\u0000ltsxc:" + marks.size();
                    marks.put(key, new Mark(span.background().getValue(), part.getStyle().getInsertion()));
                    result.append(part.copy().setStyle(part.getStyle().withInsertion(key)));
                }
            }
            return result;
        }

        Row measure(FormattedCharSequence row, Font font) {
            if (marks.isEmpty()) return new Row(row, List.of(), font.width(row));
            List<Band> bands = new ArrayList<>();
            List<FormattedCharSequence> glyphs = new ArrayList<>();
            float[] width = {0};
            row.accept((index, style, cp) -> {
                Mark mark = marks.get(style.getInsertion());
                var glyph = FormattedCharSequence.codepoint(cp,
                        mark == null ? style : style.withInsertion(mark.insertion));
                glyphs.add(glyph);
                int left = Mth.ceil(width[0]);
                width[0] += font.getSplitter().stringWidth(glyph);
                if (mark != null) {
                    if (!bands.isEmpty() && bands.getLast().color == mark.color && bands.getLast().right == left) {
                        left = bands.removeLast().left;
                    }
                    bands.add(new Band(left, Mth.ceil(width[0]), mark.color));
                }
                return true;
            });
            return new Row(FormattedCharSequence.composite(glyphs), List.copyOf(bands), Mth.ceil(width[0]));
        }
    }
}
