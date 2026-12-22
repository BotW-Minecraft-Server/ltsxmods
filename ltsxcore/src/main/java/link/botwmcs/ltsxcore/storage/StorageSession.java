package link.botwmcs.ltsxcore.storage;

import link.botwmcs.ltsxcore.api.management.ModuleManagement;
import link.botwmcs.ltsxcore.api.storage.ModuleStorage;
import link.botwmcs.ltsxcore.api.storage.Storage;
import link.botwmcs.ltsxcore.api.storage.StorageKey;
import net.minecraft.server.MinecraftServer;

import java.util.EnumMap;

/** 逐服、逐模块签发。关闭后旧引用不再持有服务器，也不能绑定下一轮的目标。 */
public final class StorageSession implements AutoCloseable {
    private final StorageRegistry registry;
    private final EnumMap<StorageScope, StorageMetrics> metrics = new EnumMap<>(StorageScope.class);
    private MinecraftServer server;
    private boolean binding = true;
    private boolean running;
    boolean busy;

    public StorageSession(MinecraftServer server, StorageRegistry registry, ModuleManagement reports) {
        this.server = server;
        this.registry = registry;
        registry.counts.forEach((scope, count) -> metrics.put(scope, new StorageMetrics(reports, scope, count)));
    }

    public ModuleStorage view() { return this::bind; }
    public void finishBinding() { binding = false; }

    public void start() {
        metrics.values().forEach(StorageMetrics::start);
        running = true;
    }

    private <S extends Storage<?, ?>> S bind(StorageKey<S> key) {
        if (server == null || !server.isSameThread() || !binding) {
            throw new IllegalStateException("Bind storage during module startup");
        }
        if (!(key instanceof StorageRegistry.Key<S> entry) || entry.registry() != registry) {
            throw new IllegalArgumentException("Foreign storage key");
        }
        return entry.factory().apply(this);
    }

    StorageMetrics metrics(StorageScope scope) { return metrics.get(scope); }

    MinecraftServer current() {
        var active = server;
        if (active == null) return null;
        if (!active.isSameThread()) throw new IllegalStateException("Storage outside the server thread");
        return running ? active : null;
    }

    @Override public void close() {
        running = false;
        server = null;
        metrics.clear();
    }
}
