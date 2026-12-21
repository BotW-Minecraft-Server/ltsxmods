package link.botwmcs.ltsxcore.database;

import java.util.HashSet;
import java.util.Map;

import static link.botwmcs.ltsxcore.api.database.DbResult.Error.*;
import static link.botwmcs.ltsxcore.database.DbFailure.check;

/** 只展开 SQL 词法层的表占位符。实际读写权限由 SQLite 编译回调判定。 */
final class SqlTemplate {
    static String render(String sql, Map<String, String> tables) {
        var used = new HashSet<String>();
        var result = new StringBuilder();
        int i = 0;
        while (i < sql.length()) {
            char c = sql.charAt(i);
            int start = i++;
            if (c == '{') {
                int end = sql.indexOf('}', i);
                check(end >= i, INVALID_SQL);
                String alias = sql.substring(i, end);
                check(tables.containsKey(alias), ACCESS_DENIED);
                used.add(alias);
                result.append(tables.get(alias));
                i = end + 1;
                continue;
            }
            if (c == '\'' || c == '"' || c == '`' || c == '[') {
                char close = c == '[' ? ']' : c;
                while (true) {
                    int end = sql.indexOf(close, i);
                    check(end >= i, INVALID_SQL);
                    i = end + 1;
                    if (c == '[' || i == sql.length() || sql.charAt(i) != close) break;
                    i++;
                }
            } else if (sql.startsWith("--", start)) {
                int newline = sql.indexOf('\n', i);
                i = newline < 0 ? sql.length() : newline;
            } else if (sql.startsWith("/*", start)) {
                int end = sql.indexOf("*/", i + 1);
                check(end >= 0, INVALID_SQL);
                i = end + 2;
            } else if (c == '?' && i < sql.length() && Character.isDigit(sql.charAt(i)) ||
                    c == ':' || c == '@' || c == '$') {
                throw new DbFailure(PARAMETERS);
            }
            result.append(sql, start, i);
        }
        check(used.equals(tables.keySet()), PARAMETERS);
        return result.toString();
    }
}
