package link.botwmcs.ltsxcore.api.database;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/** 本服、本模块的数据库入口。运行阶段只在服务器线程异步提交。 */
public interface ModuleDatabase {
    /** 本模块 onStart 声明自有表。 */
    <R> Table<R> request(Class<R> rowType, Supplier<? extends TableDefinition<R>> factory);

    /** 本模块 onReady 绑定直接依赖已授权的表。 */
    <R> ReadTable<R> requireRead(String owner, Class<R> rowType);
    <R> Table<R> requireReadWrite(String owner, Class<R> rowType);

    <R> DbTask<List<R>> query(Sql sql, Class<R> resultType, Object... args);
    DbTask<Integer> execute(Sql sql, Object... args);

    /** work 在数据库线程执行，不得访问游戏对象或等待服务器回调。 */
    <T> DbTask<T> transaction(Function<Transaction, T> work);

    /** 只在自己的 onStopping 中提交最终事务，终态可在 onStop 核对。 */
    <T> DbTask<T> finalWrite(Function<Transaction, T> work);
}
