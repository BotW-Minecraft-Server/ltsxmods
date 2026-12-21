package link.botwmcs.ltsxcore.client.chat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import link.botwmcs.ltsxcore.api.chat.ChatCardDefinition;
import link.botwmcs.ltsxcore.api.chat.ChatMessageId;
import link.botwmcs.ltsxcore.chat.network.ChatCodecs;
import link.botwmcs.ltsxcore.chat.network.ChatPayloads;
import link.botwmcs.ltsxcore.chat.network.ChatPayloads.Status;
import link.botwmcs.ltsxcore.client.api.chat.ChatLine;
import link.botwmcs.ltsxcore.client.api.chat.ChatLineHandle;
import link.botwmcs.ltsxcore.client.api.chat.ComponentChatLine;
import link.botwmcs.ltsxcore.client.gui.components.LtsxChatComponent;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 每次进入游戏阶段创建新映射。旧连接的延迟包和点击都不能作用于新的历史。 */
public final class ClientChatSession {
    private static final Logger LOG = LoggerFactory.getLogger("ltsxcore/chat");
    private static @Nullable ClientChatSession active;

    private record Display(ChatLine line, @Nullable ChatCardDefinition<?, ?> definition) {}
    private static final class Delivery {
        final ChatLineHandle handle;
        final Display display;
        boolean submitted;

        Delivery(ChatLineHandle handle, Display display) {
            this.handle = handle;
            this.display = display;
        }
    }

    private final ClientPacketListener listener;
    private final PacketSender sender;
    private final Map<ChatMessageId, Delivery> deliveries = new HashMap<>();
    private UUID connectionId;
    private long lastSequence;

    private ClientChatSession(ClientPacketListener listener, PacketSender sender) {
        this.listener = listener;
        this.sender = sender;
    }

    public static void register() {
        ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> {
            if (active != null) active.close();
            active = new ClientChatSession(listener, sender);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> client.execute(() -> {
            if (active != null && active.listener == listener) active.close();
        }));
        if (!ClientPlayNetworking.registerGlobalReceiver(ChatPayloads.Add.TYPE, (packet, context) -> {
            if (current(context)) active.add(packet);
        }) || !ClientPlayNetworking.registerGlobalReceiver(ChatPayloads.Replace.TYPE, (packet, context) -> {
            if (current(context)) active.replace(packet);
        }) || !ClientPlayNetworking.registerGlobalReceiver(ChatPayloads.Remove.TYPE, (packet, context) -> {
            if (current(context)) active.remove(packet);
        })) throw new IllegalStateException("Duplicate LTSX client chat receiver");
    }

    private static boolean current(ClientPlayNetworking.Context context) {
        return active != null && active.listener == context.client().getConnection()
                && active.sender == context.responseSender();
    }

    private void close() {
        active = null;
        for (var delivery : deliveries.values()) delivery.handle.remove();
        deliveries.clear();
    }

    private Display render(String owner, byte[] bytes) {
        var registry = listener.registryAccess();
        return switch (ChatCodecs.decodeBody(registry, bytes)) {
            case ChatCodecs.Text(var type, var text) -> new Display(type == null
                    ? ComponentChatLine.of(text) : ComponentChatLine.of(type, text), null);
            case ChatCodecs.Rich(var type, var text) -> new Display(type == null
                    ? ComponentChatLine.of(text) : ComponentChatLine.of(type, text), null);
            case ChatCodecs.Card(var id, var data) -> {
                var binding = ChatCardRenderers.require(owner, id);
                yield new Display(binding.create(registry, data), binding.definition());
            }
        };
    }

    private void add(ChatPayloads.Add packet) {
        var id = packet.id();
        if (connectionId == null) connectionId = id.connectionId();
        if (!connectionId.equals(id.connectionId()) || id.sequence() <= lastSequence) return;
        lastSequence = id.sequence();
        try {
            var display = render(packet.moduleId(), packet.body());
            var handle = LtsxChatComponent.get().addRemote(packet.moduleId(), id, display.line);
            if (handle.isPresent()) deliveries.put(id, new Delivery(handle, display));
        } catch (RuntimeException failure) {
            LOG.warn("Rejected chat message from {} ({})", packet.moduleId(), failure.getClass().getName());
        }
        report(id, 1, deliveries.containsKey(id) ? Status.DISPLAYED : Status.REJECTED);
    }

    private void replace(ChatPayloads.Replace packet) {
        var delivery = deliveries.get(packet.id());
        if (delivery == null) {
            report(packet.id(), packet.revision(), Status.EXPIRED);
            return;
        }
        var handle = delivery.handle;
        if (packet.revision() <= handle.revision()) return;
        try {
            var display = render(handle.moduleId(), packet.body());
            if (LtsxChatComponent.get().replaceRemote(handle, packet.revision(), display.line)) {
                deliveries.put(packet.id(), new Delivery(handle, display));
                report(packet.id(), packet.revision(), Status.DISPLAYED);
                return;
            }
        } catch (RuntimeException failure) {
            LOG.warn("Rejected chat revision from {} ({})", handle.moduleId(), failure.getClass().getName());
        }
        // Never leave a previous version's buttons active if the replacement cannot be shown.
        deliveries.remove(packet.id());
        handle.remove();
        report(packet.id(), packet.revision(), Status.REJECTED);
    }

    private void remove(ChatPayloads.Remove packet) {
        var delivery = deliveries.get(packet.id());
        if (delivery == null || packet.revision() <= delivery.handle.revision()) return;
        deliveries.remove(packet.id());
        delivery.handle.remove();
    }

    private void report(ChatMessageId id, long revision, byte result) {
        if (active == this && listener == Minecraft.getInstance().getConnection() && listener.isAcceptingMessages()) {
            sender.sendPacket(new Status(id, revision, result));
        }
    }

    public static void removed(ChatLineHandle handle) {
        forget(handle, Status.EXPIRED);
    }

    /** A faulty remote card must not prevent unrelated messages from being rendered or clicked. */
    public static void rejected(ChatLineHandle handle, RuntimeException error) {
        if (handle.messageId().isEmpty()) throw error;
        LOG.warn("Discarding chat line from {} ({})", handle.moduleId(), error.getClass().getName());
        forget(handle, Status.REJECTED);
        handle.remove();
    }

    private static void forget(ChatLineHandle handle, byte result) {
        var session = active;
        if (session == null) return;
        var id = handle.messageId().orElseThrow();
        var delivery = session.deliveries.get(id);
        if (delivery != null && delivery.handle == handle) {
            session.deliveries.remove(id);
            session.report(id, handle.revision(), result);
        }
    }

    public static <A> boolean sendAction(ChatLineHandle handle, long revision, ChatCardDefinition<?, A> definition, A action) {
        var client = Minecraft.getInstance();
        var session = active;
        if (!client.isSameThread() || session == null || session.listener != client.getConnection()
                || definition.actionCodec() == null || !session.listener.isAcceptingMessages()) return false;
        var id = handle.messageId().orElse(null);
        var delivery = session.deliveries.get(id);
        if (delivery == null || delivery.handle != handle || revision != handle.revision() || delivery.submitted
                || delivery.display.definition != definition || handle.current().orElse(null) != delivery.display.line) {
            return false;
        }
        try {
            var bytes = ChatCodecs.encode(session.listener.registryAccess(), ChatCodecs.MAX_ACTION,
                    definition.actionCodec(), action);
            session.sender.sendPacket(new ChatPayloads.Action(id, revision, bytes));
            delivery.submitted = true;
            return true;
        } catch (RuntimeException failure) {
            LOG.warn("Rejected card action from {} ({})", handle.moduleId(), failure.getClass().getName());
            return false;
        }
    }
}
