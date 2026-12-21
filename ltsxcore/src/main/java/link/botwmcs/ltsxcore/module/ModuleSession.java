package link.botwmcs.ltsxcore.module;

import link.botwmcs.ltsxcore.LtsxCore;
import link.botwmcs.ltsxcore.api.config.ModuleConfig;
import link.botwmcs.ltsxcore.api.database.ModuleDatabase;
import link.botwmcs.ltsxcore.api.module.ModuleLifecycle;
import link.botwmcs.ltsxcore.api.module.ModuleRuntime;
import link.botwmcs.ltsxcore.api.permission.LtsxPerm;
import link.botwmcs.ltsxcore.api.service.ServiceRegistry;
import link.botwmcs.ltsxcore.config.ConfigManager;
import link.botwmcs.ltsxcore.database.DatabaseManager;
import link.botwmcs.ltsxcore.permission.PermissionSession;
import link.botwmcs.ltsxcore.service.ServiceTable;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.time.Duration;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/** 一次开服的启动和清理顺序。仅服务器线程写入，旧上下文始终指向原来的开服。 */
final class ModuleSession {
    private static final Logger LOGGER = LoggerFactory.getLogger("ltsxcore/module");

    private enum Phase { CREATED, STARTING, BINDING, RUNNING, STOPPING, STOPPED, FAILED }

    private final UUID serverId = UUID.randomUUID();
    private final ServiceTable services = new ServiceTable(serverId);
    private final ConfigManager configs;
    private final DatabaseManager database;
    private final ModuleDirectory directory;
    private final LinkedHashMap<String, RunningModule> started = new LinkedHashMap<>();
    private PermissionSession permissions;
    private volatile Phase phase = Phase.CREATED;

    ModuleSession(List<ModuleDirectory.Metadata> inventory, Path configDir, Path sqliteLibrary) {
        directory = new ModuleDirectory(inventory);
        configs = new ConfigManager(serverId, configDir);
        database = new DatabaseManager(serverId, configDir, sqliteLibrary, inventory.stream().collect(
                Collectors.toUnmodifiableMap(ModuleDirectory.Metadata::id, ModuleDirectory.Metadata::dependencies)));
    }

    private record Context(String moduleId, ModuleSession session, ServiceRegistry services,
                           LtsxPerm permissions, ModuleConfig config, ModuleDatabase database) implements ModuleRuntime {
        @Override public UUID serverId() { return session.serverId; }
        @Override public boolean isRunning() { return session.phase == Phase.RUNNING; }
    }

    void start(MinecraftServer server, ModuleCatalog catalog) {
        if (phase != Phase.CREATED) throw new IllegalStateException("Already started: " + serverId);
        phase = Phase.STARTING;
        String id = LtsxCore.MOD_ID;
        String step = "LuckPerms";
        try {
            permissions = new PermissionSession(server, catalog.permissions().keySet(), catalog.hasCommands());
            step = "coreConfig";
            configs.onStart(LtsxCore.MOD_ID, database::configure);
            var owners = new IdentityHashMap<ModuleLifecycle, String>();
            for (var module : catalog.modules()) {
                id = module.id();
                step = "factory";
                directory.starting(id);
                long before = System.nanoTime();
                var instance = Objects.requireNonNull(module.factory().get(), "Lifecycle factory returned null");
                var previous = owners.put(instance, id);
                if (previous != null) throw new IllegalStateException("Lifecycle instance shared with " + previous);

                step = "onStart";
                services.onStart(id, registry -> {
                    // 在进入回调前登记清理责任，包括只完成部分初始化的对象。
                    var view = permissions.forModule(module.id());
                    started.put(module.id(), new RunningModule(instance, permissions, view));
                    configs.onStart(module.id(), config -> database.onStart(module.id(), db ->
                            instance.onStart(server, new Context(module.id(), this, registry, view, config, db))));
                });
                directory.started(id, System.nanoTime() - before);
            }

            phase = Phase.BINDING;
            step = "onReady";
            for (var module : started.entrySet()) {
                id = module.getKey();
                long before = System.nanoTime();
                services.onReady(id, () -> configs.onReady(module.getKey(), () ->
                        database.onReady(module.getKey(), module.getValue().instance()::onReady)));
                directory.ready(id, System.nanoTime() - before);
            }
            id = LtsxCore.MOD_ID;
            step = "services.finishStartup";
            services.finishStartup();
            step = "permissions.start";
            permissions.start();
            step = "configs.start";
            configs.start();
            step = "database.start";
            database.start();
            directory.running();
            phase = Phase.RUNNING;
        } catch (RuntimeException | Error cause) {
            phase = Phase.FAILED;
            directory.failed(id, step);
            var failure = new IllegalStateException("Server " + serverId + " failed at " + id + "." + step, cause);
            LOGGER.error("Server {} module {} FAILED at {} ({})", serverId, id, step, cause.getClass().getName());
            closeModules(failure);
            throw failure;
        }
        // 诊断读取失败不回滚已就绪的业务，也不重新绑定服务。
        try {
            logStartup();
        } catch (RuntimeException failure) {
            LOGGER.warn("Server {} running, directory report unavailable ({})", serverId, failure.getClass().getName());
        }
    }

    List<ModuleDirectory.ModuleDescription> moduleDescriptions() {
        return directory.descriptions();
    }

    List<ServiceTable.ServiceDescription> serviceDescriptions() {
        return services.descriptions();
    }

    private void logStartup() {
        var modules = moduleDescriptions();
        var bindings = serviceDescriptions();
        for (var module : modules) {
            var mod = module.metadata();
            var timing = switch (mod.type()) {
                case CORE -> "preparation=" + micros(module.startupTime().orElseThrow());
                case MANAGED -> "start=" + micros(module.startupTime().orElseThrow())
                        + " ready=" + micros(module.readyTime().orElseThrow());
                case NATIVE -> "unmanaged";
            };
            LOGGER.info("LTSX module {} {} {} {} {}", mod.id(), mod.version(), mod.type(), module.state(), timing);
            LOGGER.debug("LTSX module {} ({}) requires {}", mod.id(), mod.name(), mod.dependencies());
        }
        for (var service : bindings) {
            LOGGER.debug("LTSX service {} provider={} bound={}", service.typeName(),
                    service.providerId(), service.boundModuleIds());
        }
        LOGGER.info("Server {} running with {} LTSX modules ({} managed), {} services, {} bindings",
                serverId, modules.size(), started.size(), bindings.size(),
                bindings.stream().mapToInt(service -> service.boundModuleIds().size()).sum());
    }

    private static String micros(Duration duration) {
        return duration.toNanos() / 1000 + " μs";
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

    void tick() {
        if (phase == Phase.RUNNING) database.tick();
    }

    void stopping() {
        if (phase != Phase.RUNNING) return;
        phase = Phase.STOPPING;
        directory.stopping();
        database.stopping();
        closePermissions();
        for (var module : started.reversed().entrySet()) {
            try {
                configs.onStopping(module.getKey(), () ->
                        database.onStopping(module.getKey(), module.getValue().instance()::onStopping));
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
        // 启动回滚和直接收到 SERVER_STOPPED 都可能跳过 onStopping。保留失败模块的原阶段。
        directory.stopping();
        closePermissions();
        database.close();
        configs.close();
        services.clear();
        while (!started.isEmpty()) {
            var module = started.pollLastEntry();
            try {
                module.getValue().instance().onStop();
            } catch (RuntimeException | Error error) {
                LOGGER.error("Server {}: {}.onStop failed", serverId, module.getKey(), error);
                if (startupFailure != null) startupFailure.addSuppressed(error);
            } finally {
                directory.stopped(module.getKey());
            }
        }
        directory.stopped(LtsxCore.MOD_ID);
        directory.clear();
    }
}
