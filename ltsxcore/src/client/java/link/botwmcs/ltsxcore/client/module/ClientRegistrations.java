package link.botwmcs.ltsxcore.client.module;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import link.botwmcs.ltsxcore.api.chat.ChatCardDefinition;
import link.botwmcs.ltsxcore.api.chat.ChatSuggestionProvider;
import link.botwmcs.ltsxcore.api.networking.NetworkMessage;
import link.botwmcs.ltsxcore.client.api.chat.ChatCardRenderer;
import link.botwmcs.ltsxcore.client.api.chat.ChatMessageReceived;
import link.botwmcs.ltsxcore.client.api.chat.ChatSuggestionIcon;
import link.botwmcs.ltsxcore.client.api.chat.ClientChatRegistration;
import link.botwmcs.ltsxcore.client.api.module.ClientRegistration;
import link.botwmcs.ltsxcore.client.api.module.ClientRuntime;
import link.botwmcs.ltsxcore.client.api.networking.ClientNetworkRegistration;
import link.botwmcs.ltsxcore.client.accessory.AccessoryRenderers;
import link.botwmcs.ltsxcore.client.api.accessory.ClientAccessoryRegistration;
import link.botwmcs.ltsxcore.client.chat.ChatCardRenderers;
import link.botwmcs.ltsxcore.client.gui.ChatSuggestionProviders;
import link.botwmcs.ltsxcore.client.networking.ClientNetworkSession;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/** 声明入口及其子入口共享一次回调的有效期，进程启动完成后停止接收声明。 */
public final class ClientRegistrations implements ClientRegistration, ClientChatRegistration, ClientNetworkRegistration {
    private static final Set<String> MODULES = new HashSet<>();
    private static boolean frozen;
    private static ClientRegistrations active;

    public static final Event<ChatMessageReceived> RECEIVED = EventFactory.createArrayBacked(ChatMessageReceived.class,
            listeners -> (message, handle) -> {
                for (var listener : listeners) {
                    try {
                        listener.onReceived(message, handle);
                    } catch (RuntimeException failure) {
                        LoggerFactory.getLogger("ltsxcore/chat").warn("Chat listener {} failed with {}",
                                listener.getClass().getName(), failure.getClass().getName());
                    }
                }
            });

    private final String moduleId;
    private final Set<ChatSuggestionProvider> providers = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<ChatMessageReceived> listeners = Collections.newSetFromMap(new IdentityHashMap<>());

    private ClientRegistrations(String moduleId) {
        this.moduleId = moduleId;
    }

    public static void register(String moduleId, Consumer<ClientRegistration> callback) {
        Objects.requireNonNull(callback);
        // Fabric 调用初始化入口时 Minecraft.gameThread 尚未赋值，渲染线程已经就绪。
        if (!RenderSystem.isOnRenderThread() || frozen || active != null) {
            throw new IllegalStateException(moduleId + ": register only during client initialization");
        }
        if (!FabricLoader.getInstance().isModLoaded(moduleId) || !MODULES.add(moduleId)) {
            throw new IllegalArgumentException("Unknown or duplicate client module " + moduleId);
        }
        active = new ClientRegistrations(moduleId);
        try {
            callback.accept(active);
        } finally {
            active = null;
        }
    }

    public static void freeze() {
        frozen = true;
    }

    private void checkOpen() {
        if (!RenderSystem.isOnRenderThread() || active != this) {
            throw new IllegalStateException(moduleId + ": outside client registration callback");
        }
    }

    private void checkOwner(Identifier id) {
        checkOpen();
        if (!moduleId.equals(id.getNamespace())) {
            throw new IllegalArgumentException(moduleId + " cannot register " + id);
        }
    }

    @Override public ClientAccessoryRegistration accessories() {
        checkOpen();
        return (item, renderer) -> {
            checkOwner(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item));
            AccessoryRenderers.register(item, renderer);
        };
    }

    @Override public ClientChatRegistration chat() {
        checkOpen();
        return this;
    }

    @Override public ClientNetworkRegistration networking() {
        checkOpen();
        return this;
    }

    @Override public <D> void registerCard(ChatCardDefinition<D, ?> definition, ChatCardRenderer<D> renderer) {
        checkOwner(definition.id());
        ChatCardRenderers.register(definition, renderer);
    }

    @Override public void registerSuggestion(ChatSuggestionProvider provider, @Nullable ChatSuggestionIcon icon) {
        checkOpen();
        if (!providers.add(Objects.requireNonNull(provider))) {
            throw new IllegalArgumentException(moduleId + ": duplicate chat suggestion provider");
        }
        ChatSuggestionProviders.register(provider, icon);
    }

    @Override public void onReceived(ChatMessageReceived listener) {
        checkOpen();
        if (!listeners.add(Objects.requireNonNull(listener))) {
            throw new IllegalArgumentException(moduleId + ": duplicate chat listener");
        }
        RECEIVED.register(listener);
    }

    @Override public <T> void receive(NetworkMessage<T> message, BiConsumer<ClientRuntime, T> handler) {
        checkOwner(message.id());
        ClientNetworkSession.receive(message, handler);
    }
}
