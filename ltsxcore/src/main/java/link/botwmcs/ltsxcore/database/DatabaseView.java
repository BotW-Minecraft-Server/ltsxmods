package link.botwmcs.ltsxcore.database;

import link.botwmcs.ltsxcore.api.database.*;

import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static link.botwmcs.ltsxcore.api.database.DbResult.Error.*;
import static link.botwmcs.ltsxcore.database.DbFailure.check;

/** 表视图只持有本服声明和绑定身份。服务器线程提交前复制值，事务内则直接复用同一套操作。 */
final class DatabaseView implements ModuleDatabase {
    @FunctionalInterface
    interface Operation<T> { T run(Sqlite db); }

    private record Binding(TablePlan.Id id, boolean write) {}

    private final DatabaseManager manager;
    private final Map<Binding, ReadTable<?>> bindings = new HashMap<>();
    final String module;

    DatabaseView(DatabaseManager manager, String module) {
        this.manager = manager;
        this.module = module;
    }

    @Override public <R> Table<R> request(Class<R> type, Supplier<? extends TableDefinition<R>> factory) {
        return new Writable<>(this, manager.declare(this, type, factory));
    }

    @Override public <R> ReadTable<R> requireRead(String owner, Class<R> type) {
        return require(owner, type, false);
    }

    @Override public <R> Table<R> requireReadWrite(String owner, Class<R> type) {
        return (Table<R>) require(owner, type, true);
    }

    @SuppressWarnings("unchecked")
    private <R> ReadTable<R> require(String owner, Class<R> type, boolean write) {
        TablePlan<R> plan = manager.bind(this, owner, type, write);
        return (ReadTable<R>) bindings.computeIfAbsent(new Binding(plan.id, write),
                ignored -> write ? new Writable<>(this, plan) : new View<>(this, plan));
    }

    void clear() { bindings.clear(); }

    private <T> DbTask<T> submit(Supplier<Operation<T>> operation) {
        return manager.submit(this, operation, false);
    }

    @Override public <R> DbTask<List<R>> query(Sql sql, Class<R> type, Object... args) {
        return submit(() -> queryOperation(sql, type, args));
    }

    @Override public DbTask<Integer> execute(Sql sql, Object... args) {
        return submit(() -> executeOperation(sql, args));
    }

    @Override public <T> DbTask<T> transaction(Function<Transaction, T> work) {
        return submit(() -> db -> new Tx(db).apply(work));
    }

    @Override public <T> DbTask<T> finalWrite(Function<Transaction, T> work) {
        return manager.submit(this, () -> db -> new Tx(db).apply(work), true);
    }

    private <R> View<R> view(ReadTable<R> table) {
        check(table instanceof View<?> v && v.owner == this, ACCESS_DENIED);
        return (View<R>) table;
    }

    private record Statement(SqlAccess access, String text, Object[] values) {}

    private Statement statement(Sql sql, Object[] args, boolean write) {
        var aliases = new HashMap<String, String>();
        var grants = new HashMap<String, Boolean>();
        sql.tables().forEach((alias, table) -> {
            var handle = view(table);
            aliases.put(alias, handle.plan.table);
            grants.merge(handle.plan.id.physical(), handle instanceof Writable<?>, Boolean::logicalOr);
        });
        var text = SqlTemplate.render(sql.template(), aliases);
        var values = Arrays.stream(args).map(RowMapping::bind).toArray();
        return new Statement(new SqlAccess(Map.copyOf(grants), write), text, values);
    }

    private <R> Operation<List<R>> queryOperation(Sql sql, Class<R> type, Object[] args) {
        var stmt = statement(sql, args, false);
        var mapping = new RowMapping<>(type);
        int limit = manager.maxRows();
        return db -> mapping.decode(db.run(stmt.access, stmt.text, stmt.values, true, limit));
    }

    private Operation<Integer> executeOperation(Sql sql, Object[] args) {
        var stmt = statement(sql, args, true);
        return db -> db.run(stmt.access, stmt.text, stmt.values, false, 0).changes();
    }

    private static class View<R> implements ReadTable<R> {
        final DatabaseView owner;
        final TablePlan<R> plan;
        final SqlAccess access;

        View(DatabaseView owner, TablePlan<R> plan) {
            this.owner = owner;
            this.plan = plan;
            boolean write = this instanceof Writable<?>;
            access = new SqlAccess(Map.of(plan.id.physical(), write), write);
        }

        @Override public DbTask<Optional<R>> find(Object... key) { return owner.submit(() -> lookup(key)); }

        @Override public DbTask<List<R>> select(Map<String, ?> equal, String order, boolean desc, int limit, int offset) {
            return owner.submit(() -> selection(equal, order, desc, limit, offset));
        }

        private Object[] keyValues(Object[] key) {
            check(key.length == plan.mapping.keys.size(), PARAMETERS);
            Object[] values = new Object[key.length];
            for (int i = 0; i < key.length; i++) values[i] = plan.mapping.keys.get(i).parameter(key[i]);
            return values;
        }

        private String predicate() {
            return plan.mapping.keys.stream().map(k -> k.sql() + "=?").collect(Collectors.joining(" AND "));
        }

        private String select() { return "SELECT " + plan.mapping.names + " FROM " + plan.table; }

        Operation<Optional<R>> lookup(Object[] key) {
            Object[] values = keyValues(key);
            String sql = select() + " WHERE " + predicate();
            return db -> plan.mapping.decode(db.run(access, sql, values, true, 1)).stream().findFirst();
        }

        Operation<List<R>> selection(Map<String, ?> equal, String order, boolean desc, int limit, int offset) {
            check(limit > 0 && offset >= 0, PARAMETERS);
            check(limit <= owner.manager.maxRows(), TOO_MANY_ROWS);
            var where = new ArrayList<String>();
            var values = new ArrayList<>();
            equal.forEach((key, value) -> {
                var column = plan.mapping.column(key);
                where.add(column.sql() + " IS ?");
                values.add(column.parameter(value));
            });
            values.add((long) limit);
            values.add((long) offset);
            String sql = select() + (where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where)) +
                    " ORDER BY " + plan.mapping.column(order).sql() + (desc ? " DESC" : " ASC") +
                    ", " + RowMapping.names(plan.mapping.keys) + " LIMIT ? OFFSET ?";
            return db -> plan.mapping.decode(db.run(access, sql, values.toArray(), true, limit));
        }

        Operation<Integer> remove(Object[] key) {
            return write("DELETE FROM " + plan.table + " WHERE " + predicate(), keyValues(key));
        }

        Operation<Integer> modify(R row, Change change) {
            var mapping = plan.mapping;
            Object[] values = mapping.encode(row);
            if (change == Change.INSERT) return write(plan.insert(), values);
            var fields = mapping.columns.stream().filter(c -> !c.key()).toList();
            if (change == Change.UPSERT) {
                var action = fields.isEmpty() ? "NOTHING" : "UPDATE SET " + fields.stream()
                        .map(c -> c.sql() + "=excluded." + c.sql()).collect(Collectors.joining(", "));
                return write(plan.insert() + " ON CONFLICT (" + RowMapping.names(mapping.keys) + ") DO " + action, values);
            }
            check(!fields.isEmpty(), PARAMETERS);
            String set = fields.stream().map(c -> c.sql() + "=?").collect(Collectors.joining(", "));
            var ordered = new ArrayList<>();
            for (var c : fields) ordered.add(values[mapping.columns.indexOf(c)]);
            for (var c : mapping.keys) ordered.add(values[mapping.columns.indexOf(c)]);
            return write("UPDATE " + plan.table + " SET " + set + " WHERE " + predicate(), ordered.toArray());
        }

        private Operation<Integer> write(String sql, Object[] args) {
            check(access.write(), ACCESS_DENIED);
            return db -> db.run(access, sql, args, false, 0).changes();
        }
    }

    private enum Change { INSERT, UPDATE, UPSERT }

    private static final class Writable<R> extends View<R> implements Table<R> {
        Writable(DatabaseView owner, TablePlan<R> plan) { super(owner, plan); }
        @Override public DbTask<Integer> insert(R row) { return owner.submit(() -> modify(row, Change.INSERT)); }
        @Override public DbTask<Integer> update(R row) { return owner.submit(() -> modify(row, Change.UPDATE)); }
        @Override public DbTask<Integer> upsert(R row) { return owner.submit(() -> modify(row, Change.UPSERT)); }
        @Override public DbTask<Integer> delete(Object... key) { return owner.submit(() -> remove(key)); }
    }

    private final class Tx implements Transaction {
        private final Sqlite db;
        private final Thread thread = Thread.currentThread();
        private boolean active = true;
        private DbFailure failed;

        Tx(Sqlite db) { this.db = db; }

        <T> T apply(Function<Transaction, T> work) {
            try {
                T result = work.apply(this);
                if (failed != null) throw failed;
                return result;
            } finally {
                active = false;
            }
        }

        private <T> T run(Supplier<Operation<T>> next) {
            check(Thread.currentThread() == thread && active, CLOSED);
            if (failed != null) throw failed;
            try {
                return next.get().run(db);
            } catch (RuntimeException | Error failure) {
                failed = failure instanceof DbFailure f ? f : new DbFailure(CALLBACK);
                throw failed;
            }
        }

        @Override public <R> Optional<R> find(ReadTable<R> table, Object... key) {
            return run(() -> view(table).lookup(key));
        }
        @Override public <R> List<R> select(ReadTable<R> table, Map<String, ?> equal, String order, boolean desc, int limit, int offset) {
            return run(() -> view(table).selection(equal, order, desc, limit, offset));
        }
        @Override public <R> int insert(Table<R> table, R row) {
            return run(() -> view(table).modify(row, Change.INSERT));
        }
        @Override public <R> int update(Table<R> table, R row) {
            return run(() -> view(table).modify(row, Change.UPDATE));
        }
        @Override public <R> int upsert(Table<R> table, R row) {
            return run(() -> view(table).modify(row, Change.UPSERT));
        }
        @Override public int delete(Table<?> table, Object... key) {
            return run(() -> view(table).remove(key));
        }
        @Override public <R> List<R> query(Sql sql, Class<R> type, Object... args) {
            return run(() -> queryOperation(sql, type, args));
        }
        @Override public int execute(Sql sql, Object... args) {
            return run(() -> executeOperation(sql, args));
        }
    }
}
