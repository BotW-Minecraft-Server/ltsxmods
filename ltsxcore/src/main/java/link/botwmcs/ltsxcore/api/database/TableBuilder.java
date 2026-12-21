package link.botwmcs.ltsxcore.api.database;

/** 仅在 define 回调内有效。索引引用实际列名，迁移每步升一个版本。 */
public interface TableBuilder<R> {
    void index(String name, String... columns);
    void seed(R row);
    void allowRead(String module);
    void allowReadWrite(String module);
    void createSql(String template);
    void migrate(int from, int to, String... statements);
}
