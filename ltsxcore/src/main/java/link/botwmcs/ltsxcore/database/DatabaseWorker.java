package link.botwmcs.ltsxcore.database;

import link.botwmcs.ltsxcore.api.database.DbResult;
import link.botwmcs.ltsxcore.api.database.DbResult.Error;
import link.botwmcs.ltsxcore.api.database.DbTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static link.botwmcs.ltsxcore.api.database.DbResult.Error.*;
import static link.botwmcs.ltsxcore.api.database.DbResult.Status.*;
import static link.botwmcs.ltsxcore.database.DbFailure.check;

/** 一服一线程一连接。未交付的终态与正在执行、等待执行的请求共享容量。 */
final class DatabaseWorker implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger("ltsxcore/database");
    private static final Set<Path> ACTIVE = ConcurrentHashMap.newKeySet();
    private static final long STARTUP_MS = 30_000;

    // 每个请求模块单独复制一致的计数。锁内只更新数字，不执行 SQL 或回调。
    static final class Counters {
        private long submitted, outstanding, queued, failures, timeouts, unknown;

        synchronized DatabaseManager.Stats read() {
            return new DatabaseManager.Stats(submitted, outstanding, queued, failures, timeouts, unknown);
        }

        synchronized void submit() {
            submitted++;
            outstanding++;
            queued++;
        }

        synchronized void begin() {
            queued--;
        }

        synchronized void finish(DbResult<?> result) {
            if (result.status() == REJECTED) queued--; // 未进入 execute
            if (result.error() != NONE) failures++;
            if (result.error() == TIMEOUT || result.error() == LOCK_TIMEOUT) timeouts++;
            if (result.status() == UNKNOWN) unknown++;
            outstanding--;
        }
    }

    private final class Task<T> implements DbTask<T> {
        private final String module;
        private final Counters counters;
        private DatabaseView.Operation<T> operation;
        private volatile DbResult<T> outcome;
        private volatile boolean cancelled;
        private boolean committing;
        private Consumer<DbResult<T>> callback;
        private boolean delivered;
        private boolean registered;

        Task(String module, Counters counters) {
            this.module = module;
            this.counters = counters;
        }

        @Override public Optional<DbResult<T>> result() { return Optional.ofNullable(outcome); }

        @Override public synchronized boolean cancel() {
            if (outcome != null || cancelled || committing) return false;
            cancelled = true;
            return true;
        }

        synchronized void commit() {
            check(!cancelled, CANCELLED);
            committing = true;
        }

        @Override public DbTask<T> onComplete(Consumer<DbResult<T>> action) {
            check(Thread.currentThread() == server && acceptingCallbacks, CLOSED);
            check(!registered, CALLBACK);
            callback = Objects.requireNonNull(action);
            registered = true;
            if (delivered) deliver(true);
            return this;
        }

        void deliver(boolean active) {
            delivered = true;
            var consumer = callback;
            callback = null;
            if (active && consumer != null) {
                try {
                    consumer.accept(outcome);
                } catch (RuntimeException | java.lang.Error failure) {
                    LOGGER.warn("module={} stage=delivery reason=CALLBACK", module);
                }
            }
        }

        void finish(DbResult.Status status, T value, Error error) {
            operation = null;
            var result = new DbResult<>(status, value, error);
            counters.finish(result);
            outcome = result;
            if (status != COMMITTED && status != REJECTED) {
                LOGGER.warn("module={} stage=transaction status={} reason={}", module, status, error);
            }
        }

        void execute(Sqlite db) {
            counters.begin();
            long until = System.nanoTime() + settings.statementTimeoutMs() * 1_000_000L;
            Supplier<Error> interrupted = () -> cancelled ? CANCELLED :
                    expired(until) || expired(shutdown) ? TIMEOUT : NONE;
            db.interruptWhen(interrupted);
            try {
                verify(interrupted);
                db.core("BEGIN");
                T result = operation.run(db);
                verify(interrupted);
                commit();
                db.core("COMMIT");
                finish(COMMITTED, result, NONE);
            } catch (Throwable failure) {
                db.interruptWhen(() -> NONE);
                Error error = failure instanceof DbFailure f ? f.error : CALLBACK;
                if (committing && !db.inTransaction()) {
                    finish(UNKNOWN, null, CONFIRMATION_LOST);
                    return;
                }
                if (db.inTransaction()) {
                    try {
                        db.core("ROLLBACK");
                    } catch (DbFailure rollback) {
                        finish(UNKNOWN, null, CONFIRMATION_LOST);
                        throw rollback; // 连接状态不再可信，退出并拒绝余下的任务。
                    }
                }
                finish(ROLLED_BACK, null, error);
            }
        }
    }

    private final CoreConfig.Database settings;
    private final Path directory;
    private final Path library;
    private final Map<String, Counters> counters = new HashMap<>();
    private final ArrayDeque<Task<?>> completions = new ArrayDeque<>();
    private final BlockingQueue<Task<?>> queue;
    private final CompletableFuture<Void> started = new CompletableFuture<>();
    private final Thread thread;
    private Thread server = Thread.currentThread();
    private boolean acceptingCallbacks = true;
    private volatile long shutdown = Long.MAX_VALUE;
    private volatile boolean closing;

    DatabaseWorker(UUID serverId, CoreConfig.Database settings, Path directory, Path library,
                   List<TablePlan<?>> plans) {
        this.settings = settings;
        this.directory = directory;
        this.library = library;
        queue = new ArrayBlockingQueue<>(settings.queueCapacity());
        thread = Thread.ofPlatform().daemon().name("ltsx-sqlite-" + serverId).unstarted(() -> loop(plans));
    }

    private static boolean expired(long deadline) {
        return deadline != Long.MAX_VALUE && System.nanoTime() - deadline >= 0;
    }

    private static void verify(Supplier<Error> condition) {
        Error error = condition.get();
        if (error != NONE) throw new DbFailure(error);
    }

    void start() {
        thread.start();
        try {
            started.get(STARTUP_MS, TimeUnit.MILLISECONDS);
        } catch (ExecutionException failure) {
            throw new DbFailure(failure.getCause() instanceof DbFailure f ? f.error : UNAVAILABLE);
        } catch (TimeoutException timeout) {
            shutdown = System.nanoTime();
            throw new DbFailure(TIMEOUT);
        } catch (InterruptedException interrupted) {
            shutdown = System.nanoTime();
            Thread.currentThread().interrupt();
            throw new DbFailure(CANCELLED);
        }
    }

    private Path file() throws IOException {
        check(!Files.isSymbolicLink(directory) && !Files.isSymbolicLink(directory.getParent()), IO);
        Path file = directory.toRealPath().resolve(settings.file());
        for (String suffix : List.of("", "-journal", "-wal", "-shm")) {
            Path candidate = file.resolveSibling(file.getFileName() + suffix);
            if (Files.notExists(candidate, LinkOption.NOFOLLOW_LINKS)) continue;
            check(Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS), IO);
            if (candidate.getFileSystem().supportedFileAttributeViews().contains("unix")) {
                check(((Number) Files.getAttribute(candidate, "unix:nlink", LinkOption.NOFOLLOW_LINKS)).intValue() == 1, IO);
            }
        }
        return file;
    }

    private void loop(List<TablePlan<?>> plans) {
        long until = System.nanoTime() + STARTUP_MS * 1_000_000L;
        try {
            check(DatabaseWorker.class.getModule().isNativeAccessEnabled(), UNAVAILABLE);
            String version = sqliteVersion();
            var file = file();
            check(ACTIVE.add(file), UNAVAILABLE);
            try (var db = new Sqlite(library, version, file, settings.busyTimeoutMs())) {
                Supplier<Error> timeout = () -> expired(until) || expired(shutdown) ? TIMEOUT : NONE;
                db.interruptWhen(timeout);
                new SchemaStore(db).initialize(plans, () -> verify(timeout));
                LOGGER.info("SQLite {} ready, tables={} thread={}", version, plans.size(), thread.getName());
                started.complete(null);
                while (!closing || !queue.isEmpty()) {
                    var task = queue.poll(10, TimeUnit.MILLISECONDS);
                    if (task != null) task.execute(db);
                }
            } finally {
                ACTIVE.remove(file);
            }
            LOGGER.info("SQLite closed, thread={}", thread.getName());
        } catch (Throwable failure) {
            closing = true;
            Error reason = failure instanceof DbFailure f ? f.error : IO;
            LOGGER.error("stage=database reason={}", reason);
            started.completeExceptionally(new DbFailure(reason));
        } finally {
            Task<?> pending;
            while ((pending = queue.poll()) != null) pending.finish(REJECTED, null, CLOSED);
        }
    }

    private static String sqliteVersion() throws IOException {
        var pins = new Properties();
        try (var in = DatabaseWorker.class.getResourceAsStream("/ltsx-sqlite.properties")) {
            pins.load(in);
        }
        return pins.getProperty("version");
    }

    boolean available() {
        return !closing && thread.isAlive();
    }

    DatabaseManager.Stats stats(String module) {
        var counter = counters.get(module);
        return counter == null ? DatabaseManager.Stats.EMPTY : counter.read();
    }

    <T> DbTask<T> submit(String module, Supplier<DatabaseView.Operation<T>> prepare) {
        var counter = counters.computeIfAbsent(module, key -> new Counters());
        counter.submit();
        var task = new Task<T>(module, counter);
        try {
            check(!closing, CLOSED);
            check(completions.size() < settings.queueCapacity(), QUEUE_FULL);
            task.operation = prepare.get();
            check(queue.offer(task), QUEUE_FULL);
            if (closing && queue.remove(task)) throw new DbFailure(CLOSED);
            completions.addLast(task);
        } catch (RuntimeException failure) {
            task.finish(REJECTED, null, failure instanceof DbFailure f ? f.error : PARAMETERS);
            task.delivered = true;
        }
        return task;
    }

    void deliver() {
        long until = System.nanoTime() + 2_000_000L;
        int budget = Math.min(completions.size(), 64);
        while (budget-- > 0 && !expired(until)) {
            var next = completions.peekFirst();
            if (next == null || next.outcome == null) break;
            completions.removeFirst().deliver(acceptingCallbacks);
        }
    }

    void stopping() {
        acceptingCallbacks = false;
        while (!completions.isEmpty() && completions.getFirst().outcome != null) {
            completions.removeFirst().deliver(false);
        }
    }

    @Override public void close() {
        if (server == null) return;
        server = null;
        acceptingCallbacks = false;
        for (var task : completions) task.deliver(false);
        completions.clear();
        shutdown = Math.min(shutdown, System.nanoTime() + settings.shutdownTimeoutMs() * 1_000_000L);
        closing = true;
        try {
            thread.join(settings.shutdownTimeoutMs() + 100L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        if (thread.isAlive()) LOGGER.error("stage=shutdown reason=TIMEOUT, database remains reserved");
    }
}
