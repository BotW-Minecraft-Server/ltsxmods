package link.botwmcs.ltsxcore.database;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** sqlite3_set_authorizer 的操作码。每次 prepare 至 finalize 使用同一份语句权限。 */
record SqlAccess(Map<String, Boolean> grants, boolean write) implements Sqlite.Authorizer {
    private static final int CREATE_INDEX = 1, CREATE_TABLE = 2, DELETE = 9, INSERT = 18, PRAGMA = 19,
            READ = 20, SELECT = 21, UPDATE = 23, ALTER_TABLE = 26, FUNCTION = 31, RECURSIVE = 33;
    private static final Set<String> FUNCTIONS = Set.of(
            "abs", "avg", "coalesce", "count", "date", "datetime", "dense_rank", "glob", "group_concat",
            "hex", "ifnull", "iif", "instr", "julianday", "length", "like", "lower", "ltrim", "max", "min",
            "nullif", "printf", "quote", "rank", "replace", "round", "row_number", "rtrim", "strftime",
            "substr", "substring", "sum", "time", "total", "trim", "typeof", "unixepoch", "upper");

    @Override
    public boolean allow(int op, String a, String b, String database, String source) {
        // source 也可能是合法的 CTE 名。其读取仍须逐表授权，嵌套来源不能写。
        if (!(database.isEmpty() || database.equals("main"))) return false;
        return switch (op) {
            case SELECT, RECURSIVE -> true;
            case READ -> grants.containsKey(a);
            case INSERT, UPDATE, DELETE -> source.isEmpty() && write && Boolean.TRUE.equals(grants.get(a));
            case FUNCTION -> FUNCTIONS.contains(b.toLowerCase(Locale.ROOT));
            default -> false;
        };
    }

    record Create(String name) implements Sqlite.Authorizer {
        @Override public boolean allow(int op, String a, String b, String db, String source) {
            if (!source.isEmpty() || !(db.isEmpty() || db.equals("main"))) return false;
            return switch (op) {
                case CREATE_TABLE -> a.equals(name);
                case CREATE_INDEX -> a.startsWith("sqlite_autoindex_") && b.equals(name);
                case READ -> a.equals(name) || a.equals("sqlite_master") && b.equals("ROWID");
                case INSERT, UPDATE -> a.equals("sqlite_master");
                case FUNCTION -> FUNCTIONS.contains(b.toLowerCase(Locale.ROOT));
                default -> false;
            };
        }
    }

    /** ADD COLUMN 带 CHECK 时 SQLite 内部会调用仅针对本表的 pragma_quick_check。 */
    record Alter(String name) implements Sqlite.Authorizer {
        @Override public boolean allow(int op, String a, String b, String db, String source) {
            if (!source.isEmpty() || !(db.isEmpty() || db.equals("main"))) return false;
            return switch (op) {
                case ALTER_TABLE -> a.equals("main") && b.equals(name);
                case READ -> a.equals(name) || a.equals("sqlite_master") || a.equals("pragma_quick_check");
                case UPDATE -> a.equals("sqlite_master") && b.equals("sql");
                case SELECT -> true;
                case PRAGMA -> a.equals("quick_check") && b.equals(name);
                case FUNCTION -> FUNCTIONS.contains(b.toLowerCase(Locale.ROOT))
                        || b.equals("sqlite_fail") || b.equals("sqlite_check_type");
                default -> false;
            };
        }
    }
}
