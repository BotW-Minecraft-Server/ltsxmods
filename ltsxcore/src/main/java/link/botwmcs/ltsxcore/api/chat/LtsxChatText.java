package link.botwmcs.ltsxcore.api.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jspecify.annotations.Nullable;

/**
 * 两端可用的富文本，背景由客户端绘制。结果可独立保存，片段列表为只读快照。
 * 原版组件及其子节点可能共享，须在所属线程按只读方式使用，修改前自行复制。
 */
public record LtsxChatText(List<Span> spans) {
    public LtsxChatText {
        spans = List.copyOf(spans);
    }

    public record Span(Component content, @Nullable TextColor background) {
        public Span {
            Objects.requireNonNull(content);
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    /** 返回新的原版根组件，子节点与片段共享。原版格式不包含背景色。 */
    public Component toComponent() {
        var result = Component.empty();
        for (Span span : spans) result.append(span.content());
        return result;
    }

    /** 用当前会话绑定的原版聊天类型装饰正文，适用于需要原版组件的调用点。 */
    public Component toComponent(ChatType.Bound type) {
        return type.decorate(toComponent());
    }

    /** 调用方持有的可变构造器，限单线程使用。后续追加不影响已构建的片段列表。 */
    public static final class Builder {
        private final List<Span> spans = new ArrayList<>();
        private Style style = Style.EMPTY;
        private TextColor background;

        private Builder() {}

        public Builder color(ChatFormatting color) {
            return color(requireColor(color));
        }

        public Builder color(int rgb) {
            return color(rgb(rgb));
        }

        private Builder color(TextColor color) {
            style = style.withColor(color);
            return this;
        }

        public Builder background(ChatFormatting color) {
            background = requireColor(color);
            return this;
        }

        public Builder background(int rgb) {
            background = rgb(rgb);
            return this;
        }

        public Builder clearBackground() {
            background = null;
            return this;
        }

        public Builder format(ChatFormatting... formats) {
            for (ChatFormatting format : formats) {
                if (format == ChatFormatting.RESET) reset();
                else style = style.applyFormat(format);
            }
            return this;
        }

        public Builder bold() { return format(ChatFormatting.BOLD); }
        public Builder italic() { return format(ChatFormatting.ITALIC); }
        public Builder underlined() { return format(ChatFormatting.UNDERLINE); }
        public Builder strikethrough() { return format(ChatFormatting.STRIKETHROUGH); }
        public Builder obfuscated() { return format(ChatFormatting.OBFUSCATED); }

        public Builder reset() {
            style = Style.EMPTY;
            return clearBackground();
        }

        public Builder append(String literal) {
            return append(Component.literal(literal));
        }

        /** 复制根组件并覆盖显式指定的样式，原有子节点仍按原版规则继承。 */
        public Builder append(Component component) {
            spans.add(new Span(component.copy().setStyle(style.applyTo(component.getStyle())), background));
            return this;
        }

        public LtsxChatText build() {
            return new LtsxChatText(spans);
        }

        private static TextColor requireColor(ChatFormatting format) {
            if (!format.isColor()) throw new IllegalArgumentException("Expected a colour, got " + format.name());
            return TextColor.fromLegacyFormat(format);
        }

        private static TextColor rgb(int value) {
            if ((value & 0xFF000000) != 0) throw new IllegalArgumentException("Expected a 24-bit RGB colour");
            return TextColor.fromRgb(value);
        }
    }
}
