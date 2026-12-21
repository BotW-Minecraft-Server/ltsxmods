package link.botwmcs.ltsxcore.api.database;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** 不可变模板。表通过 {alias} 指定，业务值用 ? 绑定。 */
public final class Sql {
    private final String template;
    private final Map<String, ReadTable<?>> tables;

    private Sql(String template, Map<String, ReadTable<?>> tables) {
        this.template = Objects.requireNonNull(template);
        this.tables = tables;
    }

    public static Sql of(String template) {
        return new Sql(template, Map.of());
    }

    public Sql table(String alias, ReadTable<?> table) {
        if (!alias.matches("[A-Za-z_][A-Za-z_0-9]*") || tables.containsKey(alias)) {
            throw new IllegalArgumentException("Invalid or duplicate SQL table alias");
        }
        var next = new HashMap<>(tables);
        next.put(alias, table);
        return new Sql(template, Map.copyOf(next));
    }

    public String template() { return template; }
    public Map<String, ReadTable<?>> tables() { return tables; }

    @Override public String toString() { return "Sql[redacted]"; }
}
