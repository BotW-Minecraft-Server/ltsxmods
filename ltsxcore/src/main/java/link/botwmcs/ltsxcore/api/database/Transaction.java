package link.botwmcs.ltsxcore.api.database;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 只在本次数据库线程回调内有效。任何一次操作失败均使整笔事务不可提交。 */
public interface Transaction {
    <R> Optional<R> find(ReadTable<R> table, Object... key);
    <R> List<R> select(ReadTable<R> table, Map<String, ?> equal, String orderBy, boolean descending, int limit, int offset);
    <R> int insert(Table<R> table, R row);
    <R> int update(Table<R> table, R row);
    <R> int upsert(Table<R> table, R row);
    int delete(Table<?> table, Object... key);
    <R> List<R> query(Sql sql, Class<R> resultType, Object... args);
    int execute(Sql sql, Object... args);
}
