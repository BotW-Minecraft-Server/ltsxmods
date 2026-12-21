package link.botwmcs.ltsxcore.api.database;

/** 已获数据写权限的本服表。返回实际受影响行数。 */
public interface Table<R> extends ReadTable<R> {
    DbTask<Integer> insert(R row);
    DbTask<Integer> update(R row);
    DbTask<Integer> upsert(R row);
    DbTask<Integer> delete(Object... key);
}
