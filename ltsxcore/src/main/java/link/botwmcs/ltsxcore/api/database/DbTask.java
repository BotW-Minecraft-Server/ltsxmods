package link.botwmcs.ltsxcore.api.database;

import java.util.Optional;
import java.util.function.Consumer;

/** 非阻塞任务。提交和登记通知在本服服务器线程执行，停服仅保留终态查询。 */
public interface DbTask<T> {
    Optional<DbResult<T>> result();
    boolean cancel();
    /** 最多登记一次。拒绝或已经交付时在服务器线程立即执行。 */
    DbTask<T> onComplete(Consumer<DbResult<T>> callback);
}
