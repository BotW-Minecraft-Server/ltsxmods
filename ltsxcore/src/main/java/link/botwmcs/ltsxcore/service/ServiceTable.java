package link.botwmcs.ltsxcore.service;

import link.botwmcs.ltsxcore.api.service.ServiceRegistry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** 一次开服的服务表。模块只持有自己的 View，表项在停服时统一释放。 */
public final class ServiceTable {
    private static final String REGISTER = "onStart";
    private static final String BIND = "onReady";

    private record Entry(Object instance, String provider, Set<String> consumers) {}

    /** 核心内部只读描述，不携带服务实例、类型键或注册表视图。 */
    public record ServiceDescription(String typeName, String providerId, List<String> boundModuleIds) {
        public ServiceDescription {
            boundModuleIds = List.copyOf(boundModuleIds);
        }
    }

    private final UUID serverId;
    private final Map<Class<?>, Entry> entries = new HashMap<>();
    private int bindingCount;
    private Thread startupThread = Thread.currentThread();
    private String currentModule;
    private String callback;
    private IllegalStateException violation;

    public ServiceTable(UUID serverId) {
        this.serverId = serverId;
    }

    public void onStart(String moduleId, Consumer<ServiceRegistry> action) {
        invoke(moduleId, REGISTER, () -> action.accept(new View(moduleId)));
    }

    public void onReady(String moduleId, Runnable action) {
        invoke(moduleId, BIND, action);
    }

    private void invoke(String moduleId, String phase, Runnable action) {
        synchronized (this) {
            if (violation != null) throw violation;
            if (Thread.currentThread() != startupThread || callback != null) {
                throw new IllegalStateException("Invalid service callback: " + moduleId + "." + phase);
            }
            currentModule = moduleId;
            callback = phase;
        }
        // 模块代码在锁外执行，其他线程的违规请求可以立即被拒绝。
        IllegalStateException rejected;
        try {
            action.run();
        } catch (RuntimeException | Error failure) {
            synchronized (this) {
                if (violation == null || violation == failure) throw failure;
                violation.addSuppressed(failure);
            }
        } finally {
            synchronized (this) {
                rejected = violation;
                currentModule = null;
                callback = null;
            }
        }
        // 即使模块捕获了登记或绑定异常，也不能带着不完整的服务进入下一阶段。
        if (rejected != null) throw rejected;
    }

    public synchronized void finishStartup() {
        if (violation != null) throw violation;
        startupThread = null;
    }

    /** 冻结后在复制前核对采集预算，服务键和去重后的绑定各计一项。 */
    public synchronized int descriptionSize() {
        if (startupThread != null) throw new IllegalStateException("Service binding is still open");
        return entries.size() + bindingCount;
    }

    public List<ServiceDescription> descriptions() {
        record Binding(String name, String provider, Set<String> consumers) {}
        var copy = new ArrayList<Binding>();
        synchronized (this) {
            if (startupThread != null) throw new IllegalStateException("Service binding is still open");
            entries.forEach((type, entry) -> copy.add(new Binding(type.getName(), entry.provider(),
                    Set.copyOf(entry.consumers()))));
        }
        return copy.stream().sorted(Comparator.comparing(Binding::name))
                .map(item -> new ServiceDescription(item.name(), item.provider(),
                        item.consumers().stream().sorted().toList())).toList();
    }

    public synchronized void clear() {
        startupThread = null;
        violation = null;
        entries.clear();
        bindingCount = 0;
    }

    private final class View implements ServiceRegistry {
        private final String moduleId;

        private View(String moduleId) {
            this.moduleId = moduleId;
        }

        @Override
        public <T> void register(Class<T> type, T instance) {
            synchronized (ServiceTable.this) {
                check(type, REGISTER);
                if (!type.isInstance(instance)) {
                    throw reject(type, "expected a non-null instance, got "
                            + (instance == null ? "null" : instance.getClass().getName()));
                }
                var existing = entries.putIfAbsent(type, new Entry(instance, moduleId, new HashSet<>()));
                if (existing != null) throw reject(type, "already registered by " + existing.provider());
            }
        }

        @Override
        public <T> T require(Class<T> type) {
            synchronized (ServiceTable.this) {
                check(type, BIND);
                var entry = entries.get(type);
                if (entry == null) throw reject(type, "missing required service");
                if (entry.consumers().add(moduleId)) bindingCount++;
                return type.cast(entry.instance());
            }
        }

        private void check(Class<?> type, String required) {
            if (startupThread == null) throw reject(type, "service registration and binding are closed");
            if (Thread.currentThread() != startupThread) throw reject(type, "outside server thread");
            if (!moduleId.equals(currentModule) || !required.equals(callback)) {
                throw reject(type, "only allowed during " + moduleId + "." + required);
            }
            if (type == null) throw reject(null, "null service type");
            if (violation != null) throw violation;
        }

        private IllegalStateException reject(Class<?> type, String reason) {
            var failure = new IllegalStateException("Server " + serverId + " module " + moduleId
                    + " service " + (type == null ? "<null>" : type.getName())
                    + (callback == null ? "" : " during " + currentModule + "." + callback) + ": " + reason);
            if (startupThread != null && violation == null) violation = failure;
            return failure;
        }
    }
}
