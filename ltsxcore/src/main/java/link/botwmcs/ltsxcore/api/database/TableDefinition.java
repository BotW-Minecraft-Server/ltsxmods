package link.botwmcs.ltsxcore.api.database;

/** 仅在所属模块 onStart 构造一次。 */
@FunctionalInterface
public interface TableDefinition<R> {
    void define(TableBuilder<R> table);
}
