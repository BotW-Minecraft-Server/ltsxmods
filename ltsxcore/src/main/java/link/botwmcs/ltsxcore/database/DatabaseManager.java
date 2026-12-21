package link.botwmcs.ltsxcore.database;

import link.botwmcs.ltsxcore.api.config.ModuleConfig;
import link.botwmcs.ltsxcore.api.database.DbTask;
import link.botwmcs.ltsxcore.api.database.ModuleDatabase;
import link.botwmcs.ltsxcore.api.database.TableDefinition;
import link.botwmcs.ltsxcore.api.management.SnapshotView.DatabaseState;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static link.botwmcs.ltsxcore.api.database.DbResult.Error.*;
import static link.botwmcs.ltsxcore.database.DbFailure.check;

/** 每轮开服独立的授权目录。工作线程只在声明与依赖全部验证后启动。 */
public final class DatabaseManager implements AutoCloseable {
    public record Stats(long submitted, long outstanding, long queued, long failures, long timeouts, long unknown) {
        static final Stats EMPTY = new Stats(0, 0, 0, 0, 0, 0);
    }
    private enum Phase { CONFIG, START, READY, RUNNING, STOPPING, CLOSED }

    private final UUID serverId;
    private final Path directory, library;
    private final Map<String, List<String>> dependencies;
    private final Map<String, DatabaseView> views = new HashMap<>();
    private final Map<TablePlan.Id, TablePlan<?>> plans = new LinkedHashMap<>();
    private Thread server = Thread.currentThread();
    private Phase phase = Phase.CONFIG;
    private DatabaseView callback;
    private boolean building;
    private boolean invalid;
    private CoreConfig.Database settings;
    private DatabaseWorker worker;

    public DatabaseManager(UUID serverId, Path configDir, Path library, Map<String, List<String>> dependencies) {
        this.serverId = serverId;
        directory = configDir.resolve("ltsx");
        this.library = library;
        this.dependencies = Map.copyOf(dependencies);
    }

    public void configure(ModuleConfig config) {
        checkServer();
        check(phase == Phase.CONFIG, CLOSED);
        settings = config.request("main", CoreConfig.class, CoreConfig::new).value().map(CoreConfig::database).orElse(null);
        phase = Phase.START;
    }

    public void onStart(String module, Consumer<ModuleDatabase> action) {
        checkServer();
        check(phase == Phase.START && !views.containsKey(module), CLOSED);
        var view = new DatabaseView(this, module);
        views.put(module, view);
        invoke(view, () -> action.accept(view));
    }

    public void onReady(String module, Runnable action) {
        checkServer();
        check(phase == Phase.START || phase == Phase.READY, CLOSED);
        phase = Phase.READY;
        invoke(views.get(module), action);
    }

    private void invoke(DatabaseView owner, Runnable action) {
        check(callback == null && owner != null, ACCESS_DENIED);
        callback = owner;
        try {
            action.run();
        } finally {
            callback = null;
        }
    }

    private void checkServer() {
        if (server != Thread.currentThread()) throw new IllegalStateException("Database inactive or outside server thread");
    }

    <R> TablePlan<R> declare(DatabaseView view, Class<R> type, Supplier<? extends TableDefinition<R>> factory) {
        checkServer();
        check(phase == Phase.START && callback == view && !building, ACCESS_DENIED);
        building = true;
        try {
            check(settings != null && settings.enabled() && library != null, UNAVAILABLE);
            var id = TablePlan.Id.of(view.module, type);
            check(!plans.containsKey(id), SCHEMA);
            var plan = new TablePlan<>(id, type, factory);
            plans.put(id, plan);
            return plan;
        } catch (RuntimeException failure) {
            throw invalid(view, "request", failure);
        } finally {
            building = false;
        }
    }

    @SuppressWarnings("unchecked")
    <R> TablePlan<R> bind(DatabaseView view, String owner, Class<R> type, boolean write) {
        checkServer();
        check(phase == Phase.READY && callback == view, ACCESS_DENIED);
        try {
            var plan = plans.get(TablePlan.Id.of(owner, type));
            check(plan != null && plan.mapping.type == type, SCHEMA);
            check(dependencies.getOrDefault(view.module, List.of()).contains(owner), ACCESS_DENIED);
            Boolean allowed = plan.access.get(view.module);
            check(allowed != null && (!write || allowed), ACCESS_DENIED);
            return (TablePlan<R>) plan;
        } catch (RuntimeException failure) {
            throw invalid(view, "bind", failure);
        }
    }

    private DbFailure invalid(DatabaseView view, String stage, RuntimeException failure) {
        invalid = true;
        var error = failure instanceof DbFailure f ? f.error : SCHEMA;
        LoggerFactory.getLogger("ltsxcore/database").error("module={} stage={} reason={}", view.module, stage, error);
        return new DbFailure(error);
    }

    public void start() {
        checkServer();
        check(callback == null && (phase == Phase.START || phase == Phase.READY) && !invalid, SCHEMA);
        if (!plans.isEmpty()) {
            worker = new DatabaseWorker(serverId, settings, directory, library, List.copyOf(plans.values()));
            worker.start();
            for (var plan : plans.values()) {
                plan.seeds.clear();
                plan.migrations.clear();
            }
        }
        phase = Phase.RUNNING;
    }

    int maxRows() { return settings.maxRows(); }

    <T> DbTask<T> submit(DatabaseView view, Supplier<DatabaseView.Operation<T>> operation, boolean last) {
        checkServer();
        check(last ? phase == Phase.STOPPING && callback == view : phase == Phase.RUNNING, CLOSED);
        check(worker != null, UNAVAILABLE);
        return worker.submit(view.module, operation);
    }

    public void tick() {
        checkServer();
        if (phase == Phase.RUNNING && worker != null) worker.deliver();
    }

    public Stats stats(String module) {
        checkServer();
        return worker == null ? Stats.EMPTY : worker.stats(module);
    }

    /** 只读取配置解析结果与本服工作线程的内存状态，不触发开库。 */
    public DatabaseState state() {
        checkServer();
        if (settings == null) return DatabaseState.CONFIG_ERROR;
        if (!settings.enabled()) return DatabaseState.DISABLED;
        if (worker == null) return DatabaseState.IDLE;
        return worker.available() ? DatabaseState.ACTIVE : DatabaseState.UNAVAILABLE;
    }

    public void stopping() {
        checkServer();
        check(phase == Phase.RUNNING, CLOSED);
        phase = Phase.STOPPING;
        if (worker != null) worker.stopping();
    }

    public void onStopping(String module, Runnable action) {
        checkServer();
        check(phase == Phase.STOPPING, CLOSED);
        invoke(views.get(module), action);
    }

    @Override public void close() {
        if (phase == Phase.CLOSED) return;
        checkServer();
        phase = Phase.CLOSED;
        if (worker != null) worker.close();
        worker = null;
        views.values().forEach(DatabaseView::clear);
        views.clear();
        plans.clear();
        server = null;
    }
}
