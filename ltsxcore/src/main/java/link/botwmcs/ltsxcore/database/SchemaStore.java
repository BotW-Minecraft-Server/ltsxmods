package link.botwmcs.ltsxcore.database;

import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Pattern;

import static link.botwmcs.ltsxcore.api.database.DbResult.Error.*;
import static link.botwmcs.ltsxcore.database.DbFailure.check;

/** 只在所有模块就绪后执行一次启动事务。目录分别保存声明摘要和实际 SQLite 结构摘要。 */
final class SchemaStore {
    private static final String CATALOG = """
            CREATE TABLE ltsx_schema (
              owner TEXT NOT NULL, name TEXT NOT NULL, physical TEXT NOT NULL UNIQUE,
              version INTEGER NOT NULL, definition TEXT NOT NULL, digest TEXT NOT NULL,
              PRIMARY KEY (owner, name)
            ) STRICT""";
    private final Sqlite db;

    SchemaStore(Sqlite db) { this.db = db; }

    void initialize(Collection<TablePlan<?>> plans, Runnable checkTime) {
        db.core("PRAGMA trusted_schema=OFF");
        db.core("PRAGMA foreign_keys=ON");
        check(Objects.equals(1L, db.core("PRAGMA foreign_keys").scalar()), SCHEMA);
        check("delete".equals(db.core("PRAGMA journal_mode=DELETE").scalar()), SCHEMA);
        db.core("BEGIN IMMEDIATE");
        try {
            check("ok".equals(db.core("PRAGMA quick_check").scalar()), SCHEMA);
            check(db.core("SELECT 1 FROM sqlite_schema WHERE type IN ('view','trigger') LIMIT 1").data().isEmpty(), SCHEMA);
            var catalog = db.core("SELECT sql FROM sqlite_schema WHERE name='ltsx_schema'").data();
            if (catalog.isEmpty()) db.core(CATALOG);
            else check(CATALOG.equals(catalog.getFirst()[0]), SCHEMA);
            for (var plan : plans) {
                checkTime.run();
                try {
                    prepare(plan);
                } catch (DbFailure failure) {
                    LoggerFactory.getLogger("ltsxcore/database").error("owner={} table={} stage=schema reason={}",
                            plan.id.owner(), plan.id.name(), failure.error);
                    throw failure;
                }
            }
            check(db.core("PRAGMA foreign_key_check").data().isEmpty(), SCHEMA);
            checkTime.run();
            db.core("COMMIT");
        } finally {
            if (db.inTransaction()) {
                db.interruptWhen(() -> NONE);
                db.core("ROLLBACK");
            }
        }
    }

    private void prepare(TablePlan<?> plan) {
        var id = plan.id;
        var previous = db.core("SELECT physical, version, definition, digest FROM ltsx_schema WHERE owner=? AND name=?",
                id.owner(), id.name()).data();
        String definition = digest(plan.definition());
        if (previous.isEmpty()) {
            check(db.core("SELECT 1 FROM sqlite_schema WHERE name=? COLLATE NOCASE", id.physical()).data().isEmpty(), SCHEMA);
            if (plan.custom()) {
                db.run(new SqlAccess.Create(id.physical()), plan.create(), new Object[0], null, 0);
            } else db.core(plan.create());
            for (var sql : plan.indexes.values()) db.core(sql);
            verify(plan);
            for (var seed : plan.seeds) db.core(plan.insert(), seed);
            db.core("INSERT INTO ltsx_schema VALUES (?, ?, ?, ?, ?, ?)", id.owner(), id.name(),
                    id.physical(), (long) plan.version, definition, actual(id.physical()));
        } else {
            Object[] old = previous.getFirst();
            long version = (long) old[1];
            check(id.physical().equals(old[0]) && version >= 1 && version <= plan.version &&
                    actual(id.physical()).equals(old[3]), SCHEMA);
            if (version == plan.version) {
                check(definition.equals(old[2]), SCHEMA);
                verify(plan);
                return;
            }
            for (int from = (int) version; from < plan.version; from++) {
                var steps = plan.migrations.get(from);
                check(steps != null, SCHEMA);
                for (String sql : steps) migrate(plan, sql);
            }
            for (var index : plan.indexes.entrySet()) {
                if (db.core("SELECT 1 FROM sqlite_schema WHERE name=?", index.getKey()).data().isEmpty()) {
                    db.core(index.getValue());
                }
            }
            verify(plan);
            // 迁移后逐页用新行类回读，任意行映射失败会回滚全库计划。
            long offset = 0;
            while (true) {
                var rows = db.core("SELECT " + plan.mapping.names + " FROM " + plan.table +
                        " ORDER BY " + RowMapping.names(plan.mapping.keys) + " LIMIT 256 OFFSET ?", offset);
                plan.mapping.decode(rows);
                if (rows.data().size() < 256) break;
                offset += 256;
            }
            db.core("UPDATE ltsx_schema SET version=?, definition=?, digest=? WHERE owner=? AND name=?",
                    (long) plan.version, definition, actual(id.physical()), id.owner(), id.name());
        }
    }

    private void migrate(TablePlan<?> plan, String sql) {
        String name = plan.id.physical();
        if (Pattern.compile("(?i)^\\s*ALTER\\s+TABLE\\s+" + Pattern.quote(plan.table) + "\\s+ADD\\s+")
                .matcher(sql).find()) {
            db.run(new SqlAccess.Alter(name), sql, new Object[0], null, 0);
        } else {
            db.run(new SqlAccess(Map.of(name, true), true), sql, new Object[0], false, 0);
        }
    }

    private void verify(TablePlan<?> plan) {
        var name = plan.id.physical();
        check(Objects.equals(1L, db.core("SELECT strict FROM pragma_table_list WHERE schema='main' AND name=?", name).scalar()), SCHEMA);
        check(db.core("PRAGMA foreign_key_list(" + plan.table + ")").data().isEmpty(), SCHEMA);
        var columns = db.core("PRAGMA table_xinfo(" + plan.table + ")").data();
        check(columns.size() == plan.mapping.columns.size(), SCHEMA);
        var unique = new HashSet<String>();
        for (var idx : db.core("PRAGMA index_list(" + plan.table + ")").data()) {
            if (idx[3].equals("u")) {
                var fields = db.core("SELECT name FROM pragma_index_info(?)", idx[1]).data();
                if (fields.size() == 1) unique.add((String) fields.getFirst()[0]);
            }
        }
        for (int i = 0; i < columns.size(); i++) {
            var col = plan.mapping.columns.get(i);
            Object[] found = columns.get(i);
            check(col.name().equals(found[1]) && col.storage().equals(found[2]) &&
                    Objects.equals(col.nullable() ? 0L : 1L, found[3]) &&
                    Objects.equals((long) plan.mapping.keys.indexOf(col) + 1, found[5]) && found[6].equals(0L), SCHEMA);
            check(!col.unique() || unique.contains(col.name()) || col.key() && plan.mapping.keys.size() == 1, SCHEMA);
            if (col.defaultValue() != null) check(col.literal().equals(found[4]), SCHEMA);
        }
        var indexes = db.core("SELECT name, sql FROM sqlite_schema WHERE type='index' AND tbl_name=? AND sql IS NOT NULL", name);
        check(indexes.data().size() == plan.indexes.size(), SCHEMA);
        for (var index : indexes.data()) check(index[1].equals(plan.indexes.get(index[0])), SCHEMA);
    }

    private String actual(String name) {
        var rows = db.core("SELECT type,name,sql FROM sqlite_schema WHERE tbl_name=? ORDER BY type,name", name);
        check(!rows.data().isEmpty(), SCHEMA);
        var data = new StringBuilder();
        for (Object[] row : rows.data()) {
            for (Object value : row) data.append(value).append('\0');
        }
        return digest(data.toString());
    }

    private static String digest(String input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
