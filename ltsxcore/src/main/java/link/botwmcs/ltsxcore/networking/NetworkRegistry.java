package link.botwmcs.ltsxcore.networking;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import link.botwmcs.ltsxcore.api.networking.NetworkMessage;

/** 进程只读协议表。先完整收集、核对声明，再一次性安装 Fabric 通道。 */
public final class NetworkRegistry {
    private final Map<NetworkMessage<?>, String> names = new IdentityHashMap<>();
    private final List<NetworkMessage<?>> shared;
    private final List<NetworkMessage<?>> messages;
    private final String digest;

    public NetworkRegistry(List<NetworkMessage<?>> shared, List<NetworkMessage<?>> declarations) {
        this.shared = List.copyOf(shared);
        var table = new TreeMap<String, NetworkMessage<?>>();
        var all = new ArrayList<>(shared);
        all.addAll(declarations);
        for (var message : all) {
            if (table.putIfAbsent(key(message), message) != null) {
                throw new IllegalArgumentException("Duplicate channel " + message.id());
            }
        }
        messages = List.copyOf(table.values());
        table.forEach((key, message) -> names.put(message, key));
        var protocol = new StringBuilder("ltsx/configuration/1/direct/1\n");
        table.forEach((key, m) -> protocol.append(key).append(' ').append(m.version()).append(' ')
                .append(m.limits().maxBytes()).append(' ').append(m.limits().perWindow()).append('\n'));
        try {
            digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(protocol.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static String key(NetworkMessage<?> message) {
        return "play." + (message.direction() == NetworkMessage.Direction.C2S ? "c2s." : "s2c.") + message.id();
    }

    public String digest() { return digest; }
    public List<NetworkMessage<?>> messages() { return messages; }
    List<NetworkMessage<?>> shared() { return shared; }
    String name(NetworkMessage<?> message) { return names.get(message); }

    public void require(NetworkMessage<?> message, NetworkMessage.Direction direction) {
        if (message.direction() != direction || !names.containsKey(message)) {
            throw new IllegalArgumentException("Undeclared or wrong direction: " + message.id());
        }
    }
}
