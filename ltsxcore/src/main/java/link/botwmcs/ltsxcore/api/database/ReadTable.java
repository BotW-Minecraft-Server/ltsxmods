package link.botwmcs.ltsxcore.api.database;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 主键值按声明顺序给出。条件为等值匹配，排序列与条件键均使用声明的列名。 */
public interface ReadTable<R> {
    DbTask<Optional<R>> find(Object... key);
    DbTask<List<R>> select(Map<String, ?> equal, String orderBy, boolean descending, int limit, int offset);
}
