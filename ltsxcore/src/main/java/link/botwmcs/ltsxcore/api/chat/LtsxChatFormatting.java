package link.botwmcs.ltsxcore.api.chat;

import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jspecify.annotations.Nullable;

/**
 * 两端可用的无状态格式解析器，只影响展示。纯字符串可在调用线程解析，传入的原版样式按只读使用。
 * 结果与会话无关，可独立保存。列表只读，组件遵循 {@link LtsxChatText} 的使用约定。
 */
public final class LtsxChatFormatting {
    private LtsxChatFormatting() {}

    public static LtsxChatText parse(String text) {
        return parse(text, Style.EMPTY);
    }

    public static LtsxChatText parse(String text, Style base) {
        return parse(text, base, null);
    }

    /** 源码中的 UTF-16 区间，包含起点，不含终点。 */
    public record Token(int start, int end, boolean escaped) {}

    public record ParsedInput(String source, LtsxChatText text, List<Token> tokens) {
        public ParsedInput {
            tokens = List.copyOf(tokens);
        }

        public int visibleOffset(int cursor) {
            int offset = cursor;
            for (Token token : tokens) {
                if (token.start >= cursor) break;
                offset -= Math.min(token.end, cursor) - token.start;
                if (token.escaped && cursor >= token.end) offset++;
            }
            return offset;
        }

        /** 允许在词中插入格式码，排除转义后的前缀。 */
        public boolean canComplete(int cursor) {
            if (cursor <= 0 || cursor > source.length() || source.charAt(cursor - 1) != '&') return false;
            for (Token token : tokens) {
                if (token.escaped && token.end == cursor) return false;
            }
            return true;
        }

        /** 仅返回已输入的 RGB 数字，非待补全状态返回 null。 */
        public @Nullable String partialRgb(int cursor) {
            int start = source.lastIndexOf("&#", cursor - 2);
            if (start < 0 || cursor > source.length() || cursor >= start + 8 || !canComplete(start + 1)
                    || isRgb(source, start + 2)) return null;
            for (int i = start + 2; i < cursor; i++) {
                if (!HexFormat.isHexDigit(source.charAt(i))) return null;
            }
            return source.substring(start + 2, cursor);
        }
    }

    public static ParsedInput parseInput(String text) {
        List<Token> tokens = new ArrayList<>();
        return new ParsedInput(text, parse(text, Style.EMPTY, tokens), tokens);
    }

    private static LtsxChatText parse(String text, Style base, @Nullable List<Token> tokens) {
        List<LtsxChatText.Span> spans = new ArrayList<>();
        var literal = new StringBuilder();
        Style style = Style.EMPTY;
        TextColor background = null;
        for (int i = 0; i < text.length();) {
            char c = text.charAt(i++);
            if ((c != '&' && c != ChatFormatting.PREFIX_CODE) || i == text.length()) {
                literal.append(c);
                continue;
            }
            char code = text.charAt(i);
            if (c == '&' && code == '&') {
                if (tokens != null) tokens.add(new Token(i - 1, i + 1, true));
                literal.append('&');
                i++;
                continue;
            }
            ChatFormatting format = ChatFormatting.getByCode(code);
            boolean rgb = code == '#' && isRgb(text, i + 1);
            boolean transfer = (code == 'i' || code == 'I') && style.getColor() != null;
            if (format == null && !rgb && !transfer) {
                literal.append(c);
                continue;
            }
            flush(spans, literal, style.applyTo(base), background);
            if (tokens != null) tokens.add(new Token(i - 1, i + (rgb ? 7 : 1), false));
            i++;
            if (rgb) {
                int value = HexFormat.fromHexDigits(text, i, i + 6);
                // Like a legacy colour, an RGB colour also clears the five text modifiers.
                style = style.applyLegacyFormat(ChatFormatting.WHITE).withColor(value);
                i += 6;
            } else if (transfer) {
                background = style.getColor();
                style = style.withColor((TextColor) null);
            } else {
                style = style.applyLegacyFormat(format);
                if (format == ChatFormatting.RESET) background = null;
            }
        }
        flush(spans, literal, style.applyTo(base), background);
        return new LtsxChatText(spans);
    }

    private static boolean isRgb(String text, int start) {
        if (text.length() - start < 6) return false;
        for (int i = start; i < start + 6; i++) {
            if (!HexFormat.isHexDigit(text.charAt(i))) return false;
        }
        return true;
    }

    private static void flush(List<LtsxChatText.Span> spans, StringBuilder literal, Style style, TextColor background) {
        if (literal.isEmpty()) return;
        spans.add(new LtsxChatText.Span(Component.literal(literal.toString()).setStyle(style), background));
        literal.setLength(0);
    }

    /** 返回匹配前缀的格式码列表。 */
    public static List<String> suggestions(String prefix) {
        String marker = prefix.startsWith("§") ? "§" : "&";
        var codes = new ArrayList<String>();
        for (ChatFormatting format : ChatFormatting.values()) codes.add(marker + format.getChar());
        codes.add(marker + "#");
        codes.add(marker + "i");
        if (marker.equals("&")) codes.add("&&");
        return codes.stream().filter(code -> code.startsWith(prefix)).toList();
    }
}
