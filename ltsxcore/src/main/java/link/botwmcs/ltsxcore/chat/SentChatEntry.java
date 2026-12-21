package link.botwmcs.ltsxcore.chat;

import java.util.UUID;
import link.botwmcs.ltsxcore.api.chat.ChatCardDefinition;
import link.botwmcs.ltsxcore.api.chat.ChatDeliveryStatus;
import link.botwmcs.ltsxcore.api.chat.ChatMessageId;
import link.botwmcs.ltsxcore.api.chat.LtsxChatText;
import link.botwmcs.ltsxcore.api.chat.SentChatHandle;
import link.botwmcs.ltsxcore.chat.network.ChatCodecs;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** 终态句柄不再引用服务器、连接、模块处理器或卡片内容。 */
final class SentChatEntry implements SentChatHandle {
    private @Nullable ServerChatSession session;
    private final ChatMessageId id;
    private final String owner;
    private final UUID recipient;
    private long revision;
    ChatDeliveryStatus status;
    ChatCodecs.@Nullable Card card;
    boolean consumed;
    long deadline;

    SentChatEntry(ServerChatSession session, ChatMessageId id, String owner, UUID recipient) {
        this.session = session;
        this.id = id;
        this.owner = owner;
        this.recipient = recipient;
    }

    void sent(ChatCodecs.Content content, long deadline) {
        revision++;
        status = ChatDeliveryStatus.PENDING;
        card = content instanceof ChatCodecs.Card snapshot ? snapshot : null;
        consumed = false;
        this.deadline = deadline;
    }

    void finish(ChatDeliveryStatus result) {
        status = result;
        session = null;
        card = null;
    }

    @Override public ChatMessageId id() { return id; }
    @Override public String moduleId() { return owner; }
    @Override public UUID recipient() { return recipient; }
    @Override public long revision() { return revision; }
    @Override public ChatDeliveryStatus status() { return status; }

    @Override public boolean replace(ChatType.@Nullable Bound type, Component text) {
        return session != null && session.replace(this, () -> new ChatCodecs.Text(type, text));
    }

    @Override public boolean replace(ChatType.@Nullable Bound type, LtsxChatText text) {
        return session != null && session.replace(this, () -> new ChatCodecs.Rich(type, text));
    }

    @Override public <D> boolean replaceCard(ChatCardDefinition<D, ?> definition, D data) {
        return session != null && session.replace(this, () -> session.module(owner).card(definition, data));
    }

    @Override public boolean remove() {
        return session != null && session.remove(this);
    }
}
