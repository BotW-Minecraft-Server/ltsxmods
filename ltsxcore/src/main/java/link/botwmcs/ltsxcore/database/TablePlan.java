package link.botwmcs.ltsxcore.database;

import link.botwmcs.ltsxcore.api.database.DbTable;
import link.botwmcs.ltsxcore.api.database.TableBuilder;
import link.botwmcs.ltsxcore.api.database.TableDefinition;

import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static link.botwmcs.ltsxcore.api.database.DbResult.Error.SCHEMA;
import static link.botwmcs.ltsxcore.database.DbFailure.check;
import static link.botwmcs.ltsxcore.database.RowMapping.*;

final class TablePlan<R> implements TableBuilder<R> {
    record Id(String owner, String name) {
        Id {
            check(owner.matches("[a-z][a-z0-9_-]*"), SCHEMA);
            identifier(name);
        }

        static Id of(String owner, Class<?> type) {
            var table = type.getAnnotation(DbTable.class);
            check(table != null && table.version() > 0, SCHEMA);
            return new Id(owner, table.name());
        }

        String physical() { return "m" + owner.length() + "_" + owner + "_" + name; }
    }

    final Id id;
    final RowMapping<R> mapping;
    final int version;
    final String table;
    final Map<String, String> indexes = new TreeMap<>();
    final List<Object[]> seeds = new ArrayList<>();
    final Map<String, Boolean> access = new HashMap<>();
    final Map<Integer, List<String>> migrations = new HashMap<>();
    private final String generated;
    private String custom;
    private Thread defining;

    TablePlan(Id id, Class<R> type, Supplier<? extends TableDefinition<R>> factory) {
        this.id = id;
        table = quote(id.physical());
        mapping = new RowMapping<>(type);
        check(!mapping.keys.isEmpty(), SCHEMA);
        version = type.getAnnotation(DbTable.class).version();
        generated = "CREATE TABLE " + table + " (" +
                mapping.columns.stream().map(Column::ddl).collect(Collectors.joining(", ")) +
                ", PRIMARY KEY (" + names(mapping.keys) + ")) STRICT, WITHOUT ROWID";
        defining = Thread.currentThread();
        try {
            factory.get().define(this);
        } catch (RuntimeException error) {
            throw new DbFailure(SCHEMA);
        } finally {
            defining = null;
        }
    }

    private void building() { check(defining == Thread.currentThread(), SCHEMA); }

    @Override public void index(String name, String... columns) {
        building();
        check(columns.length > 0 && new HashSet<>(List.of(columns)).size() == columns.length, SCHEMA);
        String index = "i" + id.physical().length() + "_" + id.physical() + "_" + identifier(name);
        String sql = "CREATE INDEX " + quote(index) + " ON " + table + " (" +
                names(Arrays.stream(columns).map(mapping::column).toList()) + ")";
        check(indexes.putIfAbsent(index, sql) == null, SCHEMA);
    }

    @Override public void seed(R row) {
        building();
        seeds.add(mapping.encode(row));
    }

    @Override public void allowRead(String module) { allow(module, false); }
    @Override public void allowReadWrite(String module) { allow(module, true); }

    private void allow(String module, boolean write) {
        building();
        check(module.matches("[a-z][a-z0-9_-]*") && !module.equals(id.owner()) &&
                access.putIfAbsent(module, write) == null, SCHEMA);
    }

    @Override public void createSql(String template) {
        building();
        check(custom == null, SCHEMA);
        custom = SqlTemplate.render(template, Map.of("self", table));
    }

    @Override public void migrate(int from, int to, String... statements) {
        building();
        check(from >= 1 && to == from + 1 && to <= version && statements.length > 0, SCHEMA);
        var steps = Arrays.stream(statements).map(s -> SqlTemplate.render(s, Map.of("self", table))).toList();
        check(migrations.putIfAbsent(from, steps) == null, SCHEMA);
    }

    boolean custom() { return custom != null; }
    String create() { return custom == null ? generated : custom; }

    String definition() {
        return create() + "\n" + generated + "\n" + String.join("\n", indexes.values());
    }

    String insert() {
        return "INSERT INTO " + table + " (" + mapping.names + ") VALUES (" +
                String.join(", ", Collections.nCopies(mapping.columns.size(), "?")) + ")";
    }
}
