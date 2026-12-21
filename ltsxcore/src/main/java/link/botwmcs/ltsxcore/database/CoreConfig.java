package link.botwmcs.ltsxcore.database;

import link.botwmcs.ltsxcore.api.config.ConfigCategory;
import link.botwmcs.ltsxcore.api.config.ConfigRange;

import java.util.Objects;

/** 核心自有的 main 配置。先由 Config 校验，首个必需表请求才依赖其可用性。 */
public record CoreConfig(@ConfigCategory(name = "业务数据库") Database database) {
    public enum Engine { SQLITE }

    public record Database(boolean enabled, Engine engine, String file,
                           @ConfigRange(min = 1, max = 60000) int busyTimeoutMs,
                           @ConfigRange(min = 1, max = 120000) int statementTimeoutMs,
                           @ConfigRange(min = 1, max = 4096) int queueCapacity,
                           @ConfigRange(min = 1, max = 10000) int maxRows,
                           @ConfigRange(min = 1, max = 60000) int shutdownTimeoutMs) {
        public Database {
            Objects.requireNonNull(engine);
            if (!file.matches("[a-zA-Z0-9_][a-zA-Z0-9_-]{0,95}\\.(db|sqlite|sqlite3)")) {
                throw new IllegalArgumentException("Invalid database file name");
            }
        }
    }

    public CoreConfig() {
        this(new Database(true, Engine.SQLITE, "ltsx.db", 1500, 3000, 256, 1000, 5000));
    }
}
