package link.botwmcs.ltsxcore.api.chat;

/**
 * 本次查询的只读输入，位置使用 Java 字符串的 UTF-16 下标。文本可能尚未发送，不应记录或转发。
 * canCompleteFormatting 表示当前光标前是可补全的格式前缀，其他补全无需判断该值。
 */
public record ChatSuggestionContext(String text, int cursor, boolean canCompleteFormatting) {
    public ChatSuggestionContext {
        if (cursor < 0 || cursor > text.length()
                || (cursor > 0 && cursor < text.length() && Character.isSurrogatePair(
                        text.charAt(cursor - 1), text.charAt(cursor)))) {
            throw new IllegalArgumentException("Invalid chat cursor");
        }
    }

    public String beforeCursor() {
        return text.substring(0, cursor);
    }

    public int wordStart() {
        int start = cursor;
        while (start > 0 && !Character.isWhitespace(text.charAt(start - 1))) start--;
        return start;
    }

    /** 光标左侧连续的非空白字符。 */
    public String word() {
        return text.substring(wordStart(), cursor);
    }
}
