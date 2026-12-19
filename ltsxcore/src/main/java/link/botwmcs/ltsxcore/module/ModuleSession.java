package link.botwmcs.ltsxcore.module;

import link.botwmcs.ltsxcore.api.module.ModuleLifecycle;
import link.botwmcs.ltsxcore.api.module.ModuleRuntime;
import link.botwmcs.ltsxcore.api.permission.LtsxPerm;
import link.botwmcs.ltsxcore.api.service.ServiceRegistry;
import link.botwmcs.ltsxcore.permission.PermissionSession;
import link.botwmcs.ltsxcore.service.ServiceTable;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.UUID;

/** 一次开服的启动和清理顺序。仅服务器线程写入，旧上下文始终指向原来的开服。 */
final class ModuleSession {
    private static final Logger LOGGER = LoggerFactory.getLogger("ltsxcore/module");

    private enum Phase { CREATED, STARTING, BINDING, RUNNING, STOPPING, STOPPED, FAILED }

    private final UUID serverId = UUID.randomUUID();
    private final ServiceTable services = new ServiceTable(serverId);
    private final LinkedHashMap<String, RunningModule> started = new LinkedHashMap<>();
    private PermissionSession permissions;
    private volatile Phase phase = Phase.CREATED;

    private record Context(String moduleId, ModuleSession session, ServiceRegistry services,
                           LtsxPerm permissions) implements ModuleRuntime {
        @Override public UUID serverId() { return session.serverId; }
        @Override public boolean isRunning() { return session.phase == Phase.RUNNING; }
    }

    void start(MinecraftServer server, ModuleCatalog catalog) {
        if (phase != Phase.CREATED) throw new IllegalStateException("Already started: " + serverId);
        phase = Phase.STARTING;
        String id = "ltsxcore";
        String step = "LuckPerms";
        try {
            permissions = new PermissionSession(server, catalog.permissions().keySet(), catalog.hasCommands());
            var owners = new IdentityHashMap<ModuleLifecycle, String>();
            for (var module : catalog.modules()) {
                id = module.id();
                step = "factory";
                long before = System.nanoTime();
                var instance = Objects.requireNonNull(module.factory().get(), "Lifecycle factory returned null");
                var previous = owners.put(instance, id);
                if (previous != null) throw new IllegalStateException("Lifecycle instance shared with " + previous);

                step = "onStart";
                services.onStart(id, registry -> {
                    // 在进入回调前登记清理责任，包括只完成部分初始化的对象。
                    var view = permissions.forModule(module.id());
                    started.put(module.id(), new RunningModule(instance, permissions, view));
                    instance.onStart(server, new Context(module.id(), this, registry, view));
                });
                LOGGER.info("Started module {} {} in {} μs", id, module.version(), (System.nanoTime() - before) / 1000);
            }

            phase = Phase.BINDING;
            step = "onReady";
            for (var module : started.entrySet()) {
                id = module.getKey();
                services.onReady(id, module.getValue().instance()::onReady);
                LOGGER.debug("Module {} ready", id);
            }
            services.finishStartup();
            permissions.start();
            phase = Phase.RUNNING;
            LOGGER.info("Server {} running with {} LTSX modules", serverId, started.size());
        } catch (RuntimeException | Error cause) {
            phase = Phase.FAILED;
            var failure = new IllegalStateException("Server " + serverId + " failed at " + id + "." + step, cause);
            closeModules(failure);
            throw failure;
        }
    }

    boolean failed() {
        return phase == Phase.FAILED;
    }

    RunningModule runningModule(String id) {
        return phase == Phase.RUNNING ? started.get(id) : null;
    }

    PermissionSession permissions() {
        return phase == Phase.RUNNING ? permissions : null;
    }

    void stopping() {
        if (phase != Phase.RUNNING) return;
        phase = Phase.STOPPING;
        closePermissions();
        for (var module : started.reversed().entrySet()) {
            try {
                module.getValue().instance().onStopping();
            } catch (RuntimeException | Error error) {
                LOGGER.error("Server {}: {}.onStopping failed", serverId, module.getKey(), error);
            }
        }
    }

    void stop() {
        if (phase == Phase.STOPPED || phase == Phase.FAILED) return;
        phase = Phase.STOPPED;
        closeModules(null);
    }

    private void closePermissions() {
        if (permissions != null) permissions.close();
        permissions = null;
    }

    private void closeModules(Throwable startupFailure) {
        closePermissions();
        services.clear();
        while (!started.isEmpty()) {
            var module = started.pollLastEntry();
            try {
                module.getValue().instance().onStop();
            } catch (RuntimeException | Error error) {
                LOGGER.error("Server {}: {}.onStop failed", serverId, module.getKey(), error);
                if (startupFailure != null) startupFailure.addSuppressed(error);
            }
        }
    }
}
