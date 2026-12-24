package link.botwmcs.ltsxcore.module;

import link.botwmcs.ltsxcore.LtsxCore;
import link.botwmcs.ltsxcore.api.chat.ModuleChat;
import link.botwmcs.ltsxcore.api.command.ActionContext;
import link.botwmcs.ltsxcore.api.config.ModuleConfig;
import link.botwmcs.ltsxcore.api.database.ModuleDatabase;
import link.botwmcs.ltsxcore.api.management.ModuleManagement;
import link.botwmcs.ltsxcore.api.management.SnapshotResult;
import link.botwmcs.ltsxcore.api.management.SnapshotScope;
import link.botwmcs.ltsxcore.api.module.ModuleLifecycle;
import link.botwmcs.ltsxcore.api.module.ModuleRuntime;
import link.botwmcs.ltsxcore.api.permission.ModulePermissions;
import link.botwmcs.ltsxcore.api.networking.ModuleNetworking;
import link.botwmcs.ltsxcore.networking.NetworkSession;
import link.botwmcs.ltsxcore.api.service.ServiceRegistry;
import link.botwmcs.ltsxcore.chat.ServerChatSession;
import link.botwmcs.ltsxcore.config.ConfigManager;
import link.botwmcs.ltsxcore.database.DatabaseManager;
import link.botwmcs.ltsxcore.management.ManagementSession;
import link.botwmcs.ltsxcore.management.ModuleReport;
import link.botwmcs.ltsxcore.permission.PermissionSession;
import link.botwmcs.ltsxcore.service.ServiceTable;
import link.botwmcs.ltsxcore.accessory.AccessorySession;
import link.botwmcs.ltsxcore.api.accessory.ModuleAccessories;
import link.botwmcs.ltsxcore.api.storage.ModuleStorage;
import link.botwmcs.ltsxcore.storage.StorageRegistry;
import link.botwmcs.ltsxcore.storage.StorageSession;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.stream.Collectors;

/** 一次开服的启动和清理顺序。仅服务器线程写入，旧上下文始终指向原来的开服。 */
final class ModuleSession {
    private static final Logger LOGGER = LoggerFactory.getLogger("ltsxcore/module");

    private enum Phase { CREATED, STARTING, BINDING, RUNNING, STOPPING, STOPPED, FAILED }

    private final UUID serverId = UUID.randomUUID();
    private final ServiceTable services = new ServiceTable(serverId);
    private final ManagementSession management = new ManagementSession(serverId);
    private final SnapshotPublisher snapshots = new SnapshotPublisher(serverId);
    private final ConfigManager configs;
    private final DatabaseManager database;
    private final List<StorageSession> storage = new ArrayList<>();
    private final ModuleDirectory directory;
    private final LinkedHashMap<String, RunningModule> started = new LinkedHashMap<>();
    private PermissionSession permissions;
    private AccessorySession accessories;
    private RunningModule coreCommands;
    private NetworkSession network;
    private ServerChatSession chat;
    private volatile Phase phase = Phase.CREATED;

    ModuleSession(List<ModuleDirectory.Metadata> inventory, Path configDir, Path sqliteLibrary) {
        directory = new ModuleDirectory(inventory);
        configs = new ConfigManager(serverId, configDir);
        database = new DatabaseManager(serverId, configDir, sqliteLibrary, inventory.stream().collect(
                Collectors.toUnmodifiableMap(ModuleDirectory.Metadata::id, ModuleDirectory.Metadata::dependencies)));
    }

    private record Context(String moduleId, ModuleSession session, ServiceRegistry services,
                           ModulePermissions permissions, ModuleConfig config, ModuleDatabase database,
                           ModuleManagement management, ModuleChat chat, ModuleNetworking networking,
                           ModuleStorage storage, ModuleAccessories accessories) implements ModuleRuntime {
        @Override public UUID serverId() { return session.serverId; }
        @Override public boolean isRunning() { return session.phase == Phase.RUNNING; }
        @Override public SnapshotResult snapshot(ActionContext actor, SnapshotScope scope) {
            return session.snapshot(actor, scope);
        }
    }

    SnapshotResult snapshot(ActionContext actor, SnapshotScope scope) {
        if (phase != Phase.RUNNING) return SnapshotResult.Failure.DENIED;
        return snapshots.snapshot(actor, scope);
    }

    void start(MinecraftServer server, String releaseId, IntSupplier online, ModuleCatalog catalog) {
        if (phase != Phase.CREATED) throw new IllegalStateException("Already started: " + serverId);
        phase = Phase.STARTING;
        String id = LtsxCore.MOD_ID;
        String step = "LuckPerms";
        try {
            permissions = new PermissionSession(server, catalog.permissions().keySet(), catalog.hasCommands());
            accessories = new AccessorySession(server, catalog.accessories(), permissions);
            step = "networking";
            network = new NetworkSession(server, serverId, catalog.network(), permissions,
                    catalog.modules().stream().map(ModuleCatalog.Definition::id).toList());
            chat = new ServerChatSession(server, network);
            chat.bind();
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
                startModule(server, id, instance, module.storage());
                directory.started(id, System.nanoTime() - before);
            }

            phase = Phase.BINDING;
            id = LtsxCore.MOD_ID;
            step = "management.freeze";
            management.freeze();
            step = "onReady";
            for (var module : started.entrySet()) {
                id = module.getKey();
                long before = System.nanoTime();
                readyModule(id, module.getValue().instance());
                directory.ready(id, System.nanoTime() - before);
            }
            id = LtsxCore.MOD_ID;
            step = "services.finishStartup";
            services.finishStartup();
            step = "permissions.start";
            permissions.start();
            coreCommands = new RunningModule(new CoreCommands(this), permissions, permissions.forModule(LtsxCore.MOD_ID));
            step = "configs.start";
            configs.start();
            step = "database.start";
            database.start();
            step = "management.start";
            management.start();
            step = "storage.start";
            storage.forEach(StorageSession::start);
            step = "accessories.start";
            accessories.start();
            step = "networking.start";
            network.start(chat::disconnect);
            directory.running();
            chat.start();
            phase = Phase.RUNNING;
        } catch (RuntimeException | Error cause) {
            phase = Phase.FAILED;
            directory.failed(id, step);
            var failure = new IllegalStateException("Server " + serverId + " failed at " + id + "." + step, cause);
            LOGGER.error("Server {} module {} FAILED at {} ({})", serverId, id, step, cause.getClass().getName());
            closeModules(failure);
            throw failure;
        }
        // 首发在业务回滚范围之外。后续 tick 可以重试，不需要重新绑定。
        snapshots.start(releaseId, coreCommands.permissions(),
                new SnapshotCollector(directory, services, management, permissions, database, network.metrics(), online));
        // 诊断读取失败不回滚已就绪的业务，也不重新绑定服务。
        try {
            logStartup();
        } catch (RuntimeException failure) {
            LOGGER.warn("Server {} running, directory report unavailable ({})", serverId, failure.getClass().getName());
        }
    }

    private void startModule(MinecraftServer server, String id, ModuleLifecycle instance, StorageRegistry definitions) {
        services.onStart(id, registry ->
                configs.onStart(id, config ->
                database.onStart(id, db ->
                management.onStart(id, reports ->
                network.onStart(id, channels ->
                chat.onStart(id, messages -> {
                    var view = permissions.forModule(id);
                    var data = new StorageSession(server, definitions, reports);
                    storage.add(data);
                    var context = new Context(id, this, registry, view, config, db, reports, messages, channels,
                            data.view(), accessories.forModule(id, reports));
                    // 所有入口校验完成后再登记。onStart 中途失败仍需清理。
                    started.put(id, new RunningModule(instance, permissions, view));
                    instance.onStart(server, context);
                    accessories.bind(context);
                    data.finishBinding();
                }))))));
    }

    private void readyModule(String id, ModuleLifecycle instance) {
        services.onReady(id, () ->
                configs.onReady(id, () ->
                database.onReady(id, () ->
                management.onReady(id, instance::onReady))));
    }

    List<ModuleReport> managementReports() {
        return management.reports();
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
        for (var report : managementReports()) {
            LOGGER.info("LTSX management {} health={} metrics={}", report.moduleId(), report.health(),
                    report.metrics().size());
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
        if (phase != Phase.RUNNING) return null;
        return CoreCommands.PATH.equals(id) ? coreCommands : started.get(id);
    }

    PermissionSession permissions() {
        return phase == Phase.RUNNING ? permissions : null;
    }

    NetworkSession networking() {
        return phase == Phase.RUNNING ? network : null;
    }

    void tick() {
        if (phase != Phase.RUNNING) return;
        network.tick();
        chat.tick();
        database.tick();
        accessories.tick();
        snapshots.tick();
    }

    void stopping() {
        if (phase != Phase.RUNNING) return;
        phase = Phase.STOPPING;
        closePersistenceAndAccessories();
        network.close();
        chat.close();
        snapshots.close();
        management.close();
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
        coreCommands = null;
        if (permissions != null) permissions.close();
        permissions = null;
    }

    private void closeModules(Throwable startupFailure) {
        closePersistenceAndAccessories();
        if (network != null) network.close();
        if (chat != null) chat.close();
        // 启动回滚和直接收到 SERVER_STOPPED 都可能跳过 onStopping。保留失败模块的原阶段。
        snapshots.close();
        management.close();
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

    private void closePersistenceAndAccessories() {
        if (accessories != null) accessories.close();
        accessories = null;
        storage.forEach(StorageSession::close);
        storage.clear();
    }
}
