package link.botwmcs.ltsxcore.networking;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import link.botwmcs.ltsxcore.LtsxCore;
import link.botwmcs.ltsxcore.api.networking.NetworkMessage;

/** 本服固定维度。相同聊天流量只归属一个模块，无法解析的入站归属核心。 */
public final class NetworkMetrics {
    public record Key(String owner, String channel) {}
    public record Sample(long messages, long bytes, long rejected, long limited, long decodeFailures) {}
    public static final class Traffic {
        private long messages, bytes, rejected, limited, decodeFailures;

        public synchronized void accept(int size) {
            if (messages < Long.MAX_VALUE) messages++;
            bytes = Long.MAX_VALUE - bytes < size ? Long.MAX_VALUE : bytes + size;
        }

        public synchronized void reject() { if (rejected < Long.MAX_VALUE) rejected++; }
        public synchronized void limit() { if (limited < Long.MAX_VALUE) limited++; }
        public synchronized void malformed() { if (decodeFailures < Long.MAX_VALUE) decodeFailures++; }
        synchronized Sample sample() { return new Sample(messages, bytes, rejected, limited, decodeFailures); }
    }

    private final NetworkRegistry registry;
    private final Map<Key, Traffic> counters;

    public NetworkMetrics(NetworkRegistry registry, List<String> owners) {
        this.registry = registry;
        var map = new HashMap<Key, Traffic>();
        for (var channel : ConfigurationNetwork.CHANNELS) map.put(new Key(LtsxCore.MOD_ID, channel), new Traffic());
        for (var message : registry.messages()) {
            map.put(new Key(message.id().getNamespace(), registry.name(message)), new Traffic());
        }
        for (String owner : owners) {
            for (var message : registry.shared()) map.put(new Key(owner, registry.name(message)), new Traffic());
        }
        counters = Map.copyOf(map);
    }

    Traffic traffic(String owner, NetworkMessage<?> message) {
        return counters.get(new Key(owner, registry.name(message)));
    }

    Traffic configuration(String name) {
        return counters.get(new Key(LtsxCore.MOD_ID, name));
    }

    public int metricCount() { return counters.size() * 5; }
    public void forEach(BiConsumer<Key, Sample> consumer) {
        counters.forEach((key, traffic) -> consumer.accept(key, traffic.sample()));
    }
}
