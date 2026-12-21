package link.botwmcs.ltsxcore.client.chat;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import link.botwmcs.ltsxcore.api.chat.ChatCardDefinition;
import link.botwmcs.ltsxcore.networking.NetworkCodecs;
import link.botwmcs.ltsxcore.client.api.chat.ChatCardRenderer;
import link.botwmcs.ltsxcore.client.api.chat.ChatLine;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.Identifier;

public final class ChatCardRenderers {
    private static final Map<Identifier, Binding<?>> RENDERERS = new HashMap<>();

    private ChatCardRenderers() {}

    record Binding<D>(ChatCardDefinition<D, ?> definition, ChatCardRenderer<D> renderer) {
        ChatLine create(RegistryAccess registry, byte[] bytes) {
            return Objects.requireNonNull(renderer.create(NetworkCodecs.decode(registry, bytes, definition.dataCodec())));
        }
    }

    public static <D> void register(ChatCardDefinition<D, ?> definition, ChatCardRenderer<D> renderer) {
        var binding = new Binding<>(definition, Objects.requireNonNull(renderer));
        if (RENDERERS.putIfAbsent(definition.id(), binding) != null) {
            throw new IllegalArgumentException("Duplicate chat card renderer " + definition.id());
        }
    }

    static Binding<?> require(String owner, Identifier id) {
        var binding = RENDERERS.get(id);
        if (binding == null || !owner.equals(id.getNamespace())) {
            throw new IllegalArgumentException("Unknown chat card for " + owner);
        }
        return binding;
    }
}
