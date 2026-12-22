package link.botwmcs.ltsxcore.chat;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import link.botwmcs.ltsxcore.api.chat.ChatCardAction;
import link.botwmcs.ltsxcore.api.chat.ChatCardActionContext;
import link.botwmcs.ltsxcore.api.chat.ChatCardDefinition;
import link.botwmcs.ltsxcore.api.chat.ChatSendResult;
import link.botwmcs.ltsxcore.api.chat.LtsxChatText;
import link.botwmcs.ltsxcore.api.chat.ModuleChat;
import link.botwmcs.ltsxcore.api.networking.NetworkContext;
import link.botwmcs.ltsxcore.chat.network.ChatCodecs;
import link.botwmcs.ltsxcore.networking.NetworkCodecs;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

final class ModuleChatImpl implements ModuleChat {
    private record Binding<D, A>(ChatCardDefinition<D, A> definition, @Nullable ChatCardAction<D, A> handler) {
        void invoke(NetworkContext context, SentChatEntry handle, byte[] state, byte[] request) {
            var registry = context.player().registryAccess();
            var action = NetworkCodecs.decode(registry, request, definition.actionCodec());
            var data = NetworkCodecs.decode(registry, state, definition.dataCodec());
            // Reject malformed requests without spending a click. Reserve before entering module code.
            handle.consumed = true;
            handler.handle(new ChatCardActionContext<>(context.player(), handle, data, context.action()), action);
        }
    }

    private final ServerChatSession session;
    private final String owner;
    private final Map<Identifier, Binding<?, ?>> cards = new HashMap<>();
    private boolean registering = true;

    ModuleChatImpl(ServerChatSession session, String owner) {
        this.session = session;
        this.owner = owner;
    }

    void freeze() { registering = false; }
    void close() { cards.clear(); }

    @Override public <D> void registerCard(ChatCardDefinition<D, Void> definition) {
        if (definition.actionCodec() != null) throw new IllegalArgumentException("Use onAction for interactive cards");
        register(new Binding<>(definition, null));
    }

    @Override public <D, A> void onAction(ChatCardDefinition<D, A> definition, ChatCardAction<D, A> handler) {
        if (definition.actionCodec() == null) throw new IllegalArgumentException("Missing card action codec");
        register(new Binding<>(definition, Objects.requireNonNull(handler)));
    }

    private void register(Binding<?, ?> binding) {
        session.checkThread();
        if (!registering) throw new IllegalStateException("Register cards only during onStart");
        var id = binding.definition.id();
        if (!owner.equals(id.getNamespace())) throw new IllegalArgumentException(owner + " cannot register " + id);
        if (cards.putIfAbsent(id, binding) != null) throw new IllegalArgumentException("Duplicate chat card " + id);
    }

    @Override public ChatSendResult sendMessage(ServerPlayer player, ChatType.@Nullable Bound type, Component body) {
        return session.send(owner, player, () -> new ChatCodecs.Text(type, body));
    }

    @Override public ChatSendResult sendMessage(ServerPlayer player, ChatType.@Nullable Bound type, LtsxChatText body) {
        return session.send(owner, player, () -> new ChatCodecs.Rich(type, body));
    }

    @Override public <D> ChatSendResult sendCard(ServerPlayer player, ChatCardDefinition<D, ?> definition, D data) {
        return session.send(owner, player, () -> card(definition, data));
    }

    <D> ChatCodecs.Card card(ChatCardDefinition<D, ?> definition, D data) {
        var binding = cards.get(definition.id());
        if (binding == null || binding.definition != definition) {
            throw new IllegalArgumentException("Unregistered card " + definition.id() + " for " + owner);
        }
        return new ChatCodecs.Card(definition.id(), NetworkCodecs.encode(session.registries(), ChatCodecs.MAX_CARD,
                definition.dataCodec(), data));
    }

    void invoke(NetworkContext context, SentChatEntry entry, ChatCodecs.Card card, byte[] request) {
        var binding = cards.get(card.id());
        if (binding == null || binding.handler == null || entry.consumed) return;
        binding.invoke(context, entry, card.data(), request);
    }
}
