package link.botwmcs.ltsxcore.connection;

import java.util.UUID;
import java.util.function.Consumer;

import link.botwmcs.ltsxcore.networking.ConfigurationNetwork;
import net.minecraft.network.chat.Component;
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

    public record Protocol(UUID requestId, String digest) implements CustomPacketPayload {
        public static final Type<Protocol> TYPE = new Type<>(Identifier.fromNamespaceAndPath("ltsxcore", "protocol"));
        @Override public Type<Protocol> type() { return TYPE; }
    }

    private final ServerConfigurationPacketListenerImpl listener;
    private final String releaseId;
    private final String digest;
    private volatile ReleaseCheck pending;

    public ReleaseHandshake(ServerConfigurationPacketListenerImpl listener, String releaseId, String digest) {
        this.listener = listener;
        this.releaseId = releaseId;
        this.digest = digest;
    }

    @Override
    public ConfigurationTask.Type type() {
        return TASK;
    }

    @Override
    public void start(Consumer<Packet<?>> sender) {
        // 计时从本任务真正开始时算起，不包含前序配置任务的等待时间。
        var check = new ReleaseCheck(releaseId, digest, System.nanoTime());
        if (!ConfigurationNetwork.start(listener, sender, new Request(check.requestId()),
                reply -> check.reply(reply.requestId(), reply.releaseId(), System.nanoTime()),
                proof -> check.protocol(proof.requestId(), proof.digest(), System.nanoTime()))) {
            reject(listener, "LTSX 发行校验通道冲突");
            return;
        }
        pending = check;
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
        ConfigurationNetwork.finish(listener, result == ReleaseCheck.Result.MATCHED);
        switch (result) {
            case MATCHED -> {
                LOGGER.info("LTSX release handshake passed ({})", releaseId);
                return true;
            }
            case WRONG_PROTOCOL -> reject(listener, "客户端与服务器的 LTSX 网络协议不一致");
            case WRONG_RELEASE -> reject(listener, "客户端与服务器的 LTSX 发行版本不一致");
            case WRONG_REQUEST -> reject(listener, "LTSX 发行校验请求已失效");
            case TIMED_OUT -> reject(listener, "LTSX 发行校验超时");
            default -> throw new IllegalStateException("Unexpected release check result: " + result);
        }
        return false;
    }

    public static void reject(ServerConfigurationPacketListenerImpl listener, String reason) {
        LOGGER.warn("LTSX release handshake rejected: {}", reason);
        listener.disconnect(Component.literal(reason));
    }
}
