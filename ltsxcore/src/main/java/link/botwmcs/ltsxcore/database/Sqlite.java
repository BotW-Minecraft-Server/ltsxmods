package link.botwmcs.ltsxcore.database;

import link.botwmcs.ltsxcore.api.database.DbResult.Error;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;

import static java.lang.foreign.MemorySegment.NULL;
import static java.lang.foreign.ValueLayout.*;
import static link.botwmcs.ltsxcore.api.database.DbResult.Error.*;
import static link.botwmcs.ltsxcore.database.DbFailure.check;

/** Java 25 FFM。连接、回调和每个语句的内存都归创建它们的数据库线程。 */
final class Sqlite implements AutoCloseable {
    @FunctionalInterface
    interface Authorizer {
        boolean allow(int operation, String first, String second, String database, String source);
    }

    record Rows(List<String> columns, List<Object[]> data, int changes) {
        Object scalar() {
            check(data.size() == 1 && columns.size() == 1, SCHEMA);
            return data.getFirst()[0];
        }
    }

    private static final Authorizer CORE = (op, a, b, db, source) -> true;
    private static final Linker LINKER = Linker.nativeLinker();
    private static final int OPEN_READWRITE_CREATE_NOFOLLOW = 0x01000006;
    private static final int PREPARE_NO_VTAB = 0x04;
    private static final int ROW = 100, DONE = 101;

    private final Arena arena = Arena.ofConfined();
    private final SymbolLookup library;
    private final MethodHandle prepare, step, finish, readOnly, changes, close, autocommit;
    private final MethodHandle count, bindNull, bindInt, bindReal, bindString, bindBytes;
    private final MethodHandle columns, name, type, integer, real, text, blob, length;
    private final long busyNanos;
    private MemorySegment connection = NULL;
    private Authorizer access;
    private Supplier<Error> stop = () -> NONE;
    private long busySince;
    private Error interrupted = NONE;
    private boolean denied;

    Sqlite(Path runtime, String version, Path file, int busyTimeoutMs) {
        busyNanos = busyTimeoutMs * 1_000_000L;
        try {
            library = SymbolLookup.libraryLookup(runtime, arena);
            check(version.equals(string((MemorySegment) call(function("libversion", ADDRESS)))), UNAVAILABLE);
            prepare = function("prepare_v3", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS);
            step = function("step", JAVA_INT, ADDRESS);
            finish = function("finalize", JAVA_INT, ADDRESS);
            close = function("close", JAVA_INT, ADDRESS);
            autocommit = function("get_autocommit", JAVA_INT, ADDRESS);
            readOnly = function("stmt_readonly", JAVA_INT, ADDRESS);
            changes = function("changes", JAVA_INT, ADDRESS);
            count = function("bind_parameter_count", JAVA_INT, ADDRESS);
            bindNull = function("bind_null", JAVA_INT, ADDRESS, JAVA_INT);
            bindInt = function("bind_int64", JAVA_INT, ADDRESS, JAVA_INT, JAVA_LONG);
            bindReal = function("bind_double", JAVA_INT, ADDRESS, JAVA_INT, JAVA_DOUBLE);
            bindString = function("bind_text", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS);
            bindBytes = function("bind_blob", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS);
            columns = function("column_count", JAVA_INT, ADDRESS);
            name = function("column_name", ADDRESS, ADDRESS, JAVA_INT);
            type = function("column_type", JAVA_INT, ADDRESS, JAVA_INT);
            integer = function("column_int64", JAVA_LONG, ADDRESS, JAVA_INT);
            real = function("column_double", JAVA_DOUBLE, ADDRESS, JAVA_INT);
            text = function("column_text", ADDRESS, ADDRESS, JAVA_INT);
            blob = function("column_blob", ADDRESS, ADDRESS, JAVA_INT);
            length = function("column_bytes", JAVA_INT, ADDRESS, JAVA_INT);

            var out = arena.allocate(ADDRESS);
            int rc = (int) call(function("open_v2", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS),
                    arena.allocateFrom(file.toString()), out, OPEN_READWRITE_CREATE_NOFOLLOW, NULL);
            connection = out.get(ADDRESS, 0);
            ok(rc);
            // 在连接层禁用触发器和视图，授权器仍逐次检查 CTE 在内的实际表访问。
            var configure = LINKER.downcallHandle(library.find("sqlite3_db_config").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS),
                    Linker.Option.firstVariadicArg(2));
            ok((int) call(configure, connection, 1003, 0, NULL)); // ENABLE_TRIGGER
            ok((int) call(configure, connection, 1015, 0, NULL)); // ENABLE_VIEW
            ok((int) call(configure, connection, 1010, 1, NULL)); // DEFENSIVE
            ok((int) call(function("set_authorizer", JAVA_INT, ADDRESS, ADDRESS, ADDRESS), connection,
                    callback("authorize", ADDRESS, JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS), NULL));
            ok((int) call(function("busy_handler", JAVA_INT, ADDRESS, ADDRESS, ADDRESS), connection,
                    callback("busy", ADDRESS, JAVA_INT), NULL));
            call(function("progress_handler", null, ADDRESS, JAVA_INT, ADDRESS, ADDRESS),
                    connection, 500, callback("progress", ADDRESS), NULL);
        } catch (Throwable failure) {
            close();
            throw failure instanceof DbFailure f ? f : new DbFailure(UNAVAILABLE);
        }
    }

    private MethodHandle function(String name, MemoryLayout result, MemoryLayout... args) {
        return LINKER.downcallHandle(library.find("sqlite3_" + name).orElseThrow(),
                result == null ? FunctionDescriptor.ofVoid(args) : FunctionDescriptor.of(result, args));
    }

    private MemorySegment callback(String name, MemoryLayout... args) throws ReflectiveOperationException {
        var descriptor = FunctionDescriptor.of(JAVA_INT, args);
        var method = MethodHandles.lookup().findVirtual(Sqlite.class, name, descriptor.toMethodType());
        return LINKER.upcallStub(method.bindTo(this), descriptor, arena);
    }

    private static Object call(MethodHandle method, Object... arguments) {
        try {
            return method.invokeWithArguments(arguments);
        } catch (Throwable failure) {
            throw new DbFailure(IO);
        }
    }

    private static String string(MemorySegment pointer) {
        return pointer.equals(NULL) ? "" : pointer.reinterpret(Integer.MAX_VALUE).getString(0);
    }

    // 原生回调不得让 Java 异常越过 C 边界。
    private int authorize(MemorySegment ignored, int code, MemorySegment a, MemorySegment b,
                          MemorySegment db, MemorySegment source) {
        try {
            if (access != null && access.allow(code, string(a), string(b), string(db), string(source))) return 0;
        } catch (Throwable failure) {
            // 默认拒绝。
        }
        denied = true;
        return 1;
    }

    private int progress(MemorySegment ignored) {
        try {
            interrupted = stop.get();
            return interrupted == NONE ? 0 : 1;
        } catch (Throwable failure) {
            interrupted = CALLBACK;
            return 1;
        }
    }

    private int busy(MemorySegment ignored, int attempt) {
        try {
            if (progress(ignored) != 0) return 0;
            if (attempt == 0) busySince = System.nanoTime();
            long left = busyNanos - (System.nanoTime() - busySince);
            if (left <= 0) return 0;
            LockSupport.parkNanos(Math.min(left, 2_000_000L));
            return 1;
        } catch (Throwable failure) {
            return 0;
        }
    }

    private void ok(int code) {
        if (code == 0) return;
        if (interrupted != NONE) throw new DbFailure(interrupted);
        if (denied) throw new DbFailure(ACCESS_DENIED);
        throw new DbFailure(switch (code & 255) {
            case 5, 6 -> LOCK_TIMEOUT;
            case 19 -> CONSTRAINT;
            case 23 -> ACCESS_DENIED;
            case 1 -> INVALID_SQL;
            default -> IO;
        });
    }

    void interruptWhen(Supplier<Error> condition) {
        stop = condition;
    }

    boolean inTransaction() {
        return (int) call(autocommit, connection) == 0;
    }

    Rows core(String sql, Object... args) {
        return run(CORE, sql, args, null, Integer.MAX_VALUE);
    }

    /** query 为 null 时仅用于核心内部控制语句或受限的建表与迁移。 */
    Rows run(Authorizer permission, String sql, Object[] args, Boolean query, int limit) {
        check(access == null && sql.indexOf('\0') < 0, INVALID_SQL);
        interrupted = NONE;
        denied = false;
        access = permission;
        try (var local = Arena.ofConfined()) {
            var out = local.allocate(ADDRESS);
            var tail = local.allocate(ADDRESS);
            int rc = (int) call(prepare, connection, local.allocateFrom(sql), -1,
                    permission == CORE || permission instanceof SqlAccess.Alter ? 0 : PREPARE_NO_VTAB, out, tail);
            var statement = out.get(ADDRESS, 0);
            try {
                ok(rc);
                check(!statement.equals(NULL) && string(tail.get(ADDRESS, 0)).isBlank(), INVALID_SQL);
                int size = (int) call(columns, statement);
                if (query != null) {
                    check(((int) call(readOnly, statement) != 0) == query && (size > 0) == query, INVALID_SQL);
                }
                check((int) call(count, statement) == args.length, PARAMETERS);
                for (int i = 0; i < args.length; i++) bind(local, statement, i + 1, args[i]);
                var names = new ArrayList<String>(size);
                for (int i = 0; i < size; i++) names.add(string((MemorySegment) call(name, statement, i)));
                var rows = new ArrayList<Object[]>();
                while ((rc = (int) call(step, statement)) == ROW) {
                    check(rows.size() < limit, TOO_MANY_ROWS);
                    var row = new Object[size];
                    for (int i = 0; i < size; i++) row[i] = read(statement, i);
                    rows.add(row);
                }
                if (rc != DONE) ok(rc);
                return new Rows(names, rows, Boolean.FALSE.equals(query) ? (int) call(changes, connection) : 0);
            } finally {
                if (!statement.equals(NULL)) call(finish, statement);
            }
        } finally {
            access = null;
        }
    }

    // 绑定内存至少存活至 finalize，空 BLOB 必须使用非空指针。
    private void bind(Arena local, MemorySegment statement, int index, Object value) {
        int rc = switch (value) {
            case null -> (int) call(bindNull, statement, index);
            case Long n -> (int) call(bindInt, statement, index, n);
            case Double n -> (int) call(bindReal, statement, index, n);
            case String s -> {
                var data = local.allocateFrom(s);
                yield (int) call(bindString, statement, index, data, Math.toIntExact(data.byteSize() - 1), NULL);
            }
            case byte[] b -> (int) call(bindBytes, statement, index,
                    b.length == 0 ? local.allocate(1) : local.allocateFrom(JAVA_BYTE, b), b.length, NULL);
            default -> throw new DbFailure(PARAMETERS);
        };
        ok(rc);
    }

    private Object read(MemorySegment statement, int index) {
        int kind = (int) call(type, statement, index);
        return switch (kind) {
            case 1 -> call(integer, statement, index);
            case 2 -> call(real, statement, index);
            case 3, 4 -> {
                var p = (MemorySegment) call(kind == 3 ? text : blob, statement, index);
                int bytes = (int) call(length, statement, index);
                check(!p.equals(NULL) || bytes == 0 && kind == 4, IO);
                var data = bytes == 0 ? new byte[0] : p.reinterpret(bytes).toArray(JAVA_BYTE);
                if (kind == 4) yield data;
                try {
                    yield StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
                } catch (CharacterCodingException invalid) {
                    throw new DbFailure(MAPPING);
                }
            }
            case 5 -> null;
            default -> throw new DbFailure(MAPPING);
        };
    }

    @Override
    public void close() {
        if (!arena.scope().isAlive()) return;
        if (!connection.equals(NULL)) ok((int) call(close, connection));
        arena.close();
    }
}
