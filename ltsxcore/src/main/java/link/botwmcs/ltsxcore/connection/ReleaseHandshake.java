package link.botwmcs.ltsxcore.connection;

import java.util.UUID;
import java.util.function.Consumer;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 配置阶段核对双方的发行标识。每次配置都使用新的请求和连接局部接收器。 */
public final class ReleaseHandshake implements ConfigurationTask {
    private static final Logger LOGGER = LoggerFactory.getLogger("ltsxcore");
    private static final ConfigurationTask.Type TASK = new ConfigurationTask.Type("ltsxcore:release_check");
    private static final int MAX_RELEASE_LENGTH = 128;

    public record Request(UUID requestId) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath("ltsxcore", "release_request"));

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }

    public record Reply(UUID requestId, String releaseId) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(Identifier.fromNamespaceAndPath("ltsxcore", "release_reply"));

        @Override
        public Type<Reply> type() {
            return TYPE;
        }
    }

    private final ServerConfigurationPacketListenerImpl listener;
    private final String releaseId;
    private volatile ReleaseCheck pending;

    private ReleaseHandshake(ServerConfigurationPacketListenerImpl listener, String releaseId) {
        this.listener = listener;
        this.releaseId = releaseId;
    }

    public static void register(String releaseId) {
        if (releaseId.isBlank() || releaseId.length() > MAX_RELEASE_LENGTH) {
            throw new IllegalArgumentException("Invalid LTSX release ID length");
        }
        PayloadTypeRegistry.clientboundConfiguration().register(Request.TYPE,
                UUIDUtil.STREAM_CODEC.map(Request::new, Request::requestId));
        PayloadTypeRegistry.serverboundConfiguration().register(Reply.TYPE, StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Reply::requestId,
                ByteBufCodecs.stringUtf8(MAX_RELEASE_LENGTH), Reply::releaseId, Reply::new));

        ServerConfigurationConnectionEvents.CONFIGURE.register((listener, server) -> {
            if (!ServerConfigurationNetworking.canSend(listener, Request.TYPE)) {
                reject(listener, "请使用配套的 LTSX NEXT 客户端");
                return;
            }
            listener.addTask(new ReleaseHandshake(listener, releaseId));
        });
    }

    @Override
    public ConfigurationTask.Type type() {
        return TASK;
    }

    @Override
    public void start(Consumer<Packet<?>> sender) {
        // 计时从本任务真正开始时算起，不包含前序配置任务的等待时间。
        var check = new ReleaseCheck(releaseId, System.nanoTime());
        boolean registered = ServerConfigurationNetworking.registerReceiver(listener, Reply.TYPE,
                (reply, context) -> check.reply(reply.requestId(), reply.releaseId(), System.nanoTime()));
        if (!registered) {
            reject(listener, "LTSX 发行校验通道冲突");
            return;
        }
        pending = check;
        sender.accept(ServerConfigurationNetworking.createClientboundPacket(new Request(check.requestId())));
    }

    @Override
    public boolean tick() {
        var check = pending;
        if (check == null || !listener.isAcceptingMessages()) {
            return false;
        }
        var result = check.result(System.nanoTime());
        if (result == ReleaseCheck.Result.WAITING) {
            return false;
        }
        pending = null;
        ServerConfigurationNetworking.unregisterReceiver(listener, Reply.TYPE.id());
        switch (result) {
            case MATCHED -> {
                LOGGER.info("LTSX release handshake passed ({})", releaseId);
                return true;
            }
            case WRONG_RELEASE -> reject(listener, "客户端与服务器的 LTSX 发行版本不一致");
            case WRONG_REQUEST -> reject(listener, "LTSX 发行校验请求已失效");
            case TIMED_OUT -> reject(listener, "LTSX 发行校验超时");
            default -> throw new IllegalStateException("Unexpected release check result: " + result);
        }
        return false;
    }

    private static void reject(ServerConfigurationPacketListenerImpl listener, String reason) {
        LOGGER.warn("LTSX release handshake rejected: {}", reason);
        listener.disconnect(Component.literal(reason));
    }
}
