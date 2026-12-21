package link.botwmcs.ltsxcore.client.api.chat;

import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import link.botwmcs.ltsxcore.api.chat.LtsxChatFormatting;
import link.botwmcs.ltsxcore.api.chat.LtsxChatText;
import link.botwmcs.ltsxcore.client.gui.components.chat.ChatTextLayout;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jspecify.annotations.Nullable;

/**
 * 客户端文字行，保留原版组件事件和富文本背景。传入的组件与当前会话的绑定类型按只读使用。
 * 点击时原版链接与插入优先，剩余点击交给 onClick。
 */
public final class ComponentChatLine implements ChatLine {
    private final Component content;
    private final @Nullable LtsxChatText rich;
    private final UnaryOperator<Component> decorate;
    private final Predicate<ChatClickContext> click;

    private ComponentChatLine(Component content, @Nullable LtsxChatText rich, UnaryOperator<Component> decorate,
                              Predicate<ChatClickContext> click) {
        this.content = Objects.requireNonNull(content);
        this.rich = rich;
        this.decorate = decorate;
        this.click = click;
    }

    public static ComponentChatLine of(Component content) {
        return new ComponentChatLine(content, null, UnaryOperator.identity(), context -> false);
    }

    public static ComponentChatLine of(LtsxChatText text) {
        return new ComponentChatLine(text.toComponent(), text, UnaryOperator.identity(), context -> false);
    }

    /** 使用原版装饰，不改变消息来源、签名或投递方式。 */
    public static ComponentChatLine of(ChatType.Bound type, Component body) {
        return of(type.decorate(body));
    }

    public static ComponentChatLine of(ChatType.Bound type, LtsxChatText body) {
        return new ComponentChatLine(body.toComponent(type), body, type::decorate, context -> false);
    }

    public static ComponentChatLine formatted(String text) {
        return of(LtsxChatFormatting.parse(text));
    }

    /** 只解析原版普通玩家消息中已过滤的纯文字正文，保留原始装饰。 */
    public static ComponentChatLine received(GuiMessage message) {
        Component original = message.content();
        if (message.source() != GuiMessageSource.PLAYER
                || !(original.getContents() instanceof TranslatableContents translation)
                || !translation.getKey().equals("chat.type.text") || translation.getArgs().length != 2) {
            return of(original);
        }
        String body = switch (translation.getArgs()[1]) {
            case Component component -> component.tryCollapseToString();
            case String string -> string;
            default -> null;
        };
        if (body == null || (body.indexOf('&') < 0 && body.indexOf('§') < 0)) return of(original);
        var rich = LtsxChatFormatting.parse(body);
        UnaryOperator<Component> decorate = text -> {
            var display = Component.translatableWithFallback(translation.getKey(), translation.getFallback(),
                    translation.getArgs()[0], text).setStyle(original.getStyle());
            original.getSiblings().forEach(display::append);
            return display;
        };
        return new ComponentChatLine(original, rich, decorate, context -> false);
    }

    @Override
    public Component content() {
        return content;
    }

    public ComponentChatLine onClick(Predicate<ChatClickContext> action) {
        return new ComponentChatLine(content, rich, decorate, Objects.requireNonNull(action));
    }

    @Override
    public boolean mouseClicked(ChatClickContext context) {
        return click.test(context);
    }

    @Override
    public ChatLineLayout layout(ChatLayoutContext context) {
        return ChatTextLayout.create(context, content, rich, decorate);
    }
}
