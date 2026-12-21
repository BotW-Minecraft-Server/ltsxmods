package link.botwmcs.ltsxcore.database;

import link.botwmcs.ltsxcore.api.database.DbColumn;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

import static link.botwmcs.ltsxcore.api.database.DbResult.Error.*;
import static link.botwmcs.ltsxcore.database.DbFailure.check;

/** SQLite 存储类与公开记录组件之间的严格映射。列默认值仅接受对应类型的常量。 */
final class RowMapping<R> {
    private static final Map<Class<?>, Class<?>> BOXED = Map.of(
            boolean.class, Boolean.class, int.class, Integer.class, long.class, Long.class,
            float.class, Float.class, double.class, Double.class);

    static String identifier(String name) {
        check(name.matches("[a-z][a-z0-9_]{0,62}") && !name.startsWith("sqlite_") &&
                !name.startsWith("ltsx_") && !Set.of("rowid", "oid").contains(name), SCHEMA);
        return name;
    }

    static String quote(String name) { return "\"" + name + "\""; }

    static Object bind(Object value) {
        return switch (value) {
            case null -> null;
            case Boolean b -> b ? 1L : 0L;
            case Integer i -> i.longValue();
            case Long l -> l;
            case Float f when Float.isFinite(f) -> f.doubleValue();
            case Double d when Double.isFinite(d) -> d;
            case UUID u -> u.toString();
            case Enum<?> e -> e.name();
            case String s when StandardCharsets.UTF_8.newEncoder().canEncode(s) -> s;
            case byte[] bytes -> bytes.clone();
            default -> throw new DbFailure(PARAMETERS);
        };
    }

    record Column(String name, Class<?> type, Method accessor, boolean key, boolean nullable,
                  boolean unique, double min, double max, String defaultValue) {
        String sql() { return quote(name); }

        String storage() {
            if (type == Boolean.class || type == Integer.class || type == Long.class) return "INTEGER";
            if (type == Float.class || type == Double.class) return "REAL";
            if (type == byte[].class) return "BLOB";
            if (type == String.class || type.isEnum() || type == UUID.class) return "TEXT";
            throw new DbFailure(SCHEMA);
        }

        void validate() {
            boolean numbers = Number.class.isAssignableFrom(type);
            check(!key || !nullable, SCHEMA);
            check(min <= max && min != Double.POSITIVE_INFINITY && max != Double.NEGATIVE_INFINITY, SCHEMA);
            check(numbers || min == Double.NEGATIVE_INFINITY && max == Double.POSITIVE_INFINITY, SCHEMA);
            if (storage().equals("INTEGER")) check(Math.rint(min) == min && Math.rint(max) == max, SCHEMA);
            if (defaultValue != null) literal();
        }

        String literal() {
            try {
                return switch (storage()) {
                    case "INTEGER" -> {
                        if (type == Boolean.class && List.of("true", "false").contains(defaultValue)) {
                            yield defaultValue.equals("true") ? "1" : "0";
                        }
                        long value = Long.parseLong(defaultValue);
                        convert(value);
                        yield Long.toString(value);
                    }
                    case "REAL" -> {
                        double value = Double.parseDouble(defaultValue);
                        convert(value);
                        yield Double.toString(value);
                    }
                    case "TEXT" -> {
                        check(defaultValue.indexOf('\0') < 0, SCHEMA);
                        convert(defaultValue);
                        yield "'" + defaultValue.replace("'", "''") + "'";
                    }
                    case "BLOB" -> "X'" + HexFormat.of().formatHex(HexFormat.of().parseHex(defaultValue)) + "'";
                    default -> throw new DbFailure(SCHEMA);
                };
            } catch (RuntimeException invalid) {
                throw new DbFailure(SCHEMA);
            }
        }

        String ddl() {
            String s = sql();
            var checks = new ArrayList<String>();
            if (type == Boolean.class) checks.add(s + " IN (0, 1)");
            if (type == Integer.class) checks.add(s + " BETWEEN -2147483648 AND 2147483647");
            if (storage().equals("REAL")) {
                double limit = type == Float.class ? Float.MAX_VALUE : Double.MAX_VALUE;
                checks.add(s + " BETWEEN -" + limit + " AND " + limit);
            }
            if (type.isEnum()) {
                var choices = Arrays.stream(type.getEnumConstants()).map(e -> "'" + ((Enum<?>) e).name() + "'")
                        .collect(Collectors.joining(", "));
                checks.add(s + " IN (" + choices + ")");
            }
            if (Double.isFinite(min)) checks.add(s + " >= " + decimal(min));
            if (Double.isFinite(max)) checks.add(s + " <= " + decimal(max));
            return s + " " + storage() + (nullable ? "" : " NOT NULL") + (unique ? " UNIQUE" : "") +
                    (defaultValue == null ? "" : " DEFAULT " + literal()) +
                    (checks.isEmpty() ? "" : " CHECK (" + String.join(" AND ", checks) + ")");
        }

        private static String decimal(double number) {
            return BigDecimal.valueOf(number).stripTrailingZeros().toPlainString();
        }

        Object parameter(Object value) {
            check(value == null ? nullable : type.isInstance(value), MAPPING);
            if (value instanceof Number n) {
                check(Double.isFinite(n.doubleValue()), CONSTRAINT);
                if (Double.isFinite(min) || Double.isFinite(max)) {
                    var actual = new BigDecimal(n.toString());
                    check(!Double.isFinite(min) || actual.compareTo(BigDecimal.valueOf(min)) >= 0, CONSTRAINT);
                    check(!Double.isFinite(max) || actual.compareTo(BigDecimal.valueOf(max)) <= 0, CONSTRAINT);
                }
            }
            return bind(value);
        }

        Object convert(Object raw) {
            if (raw == null) {
                check(nullable, MAPPING);
                return null;
            }
            Object value = raw;
            if (type == Boolean.class && raw instanceof Long n) {
                check(n == 0 || n == 1, MAPPING);
                value = n == 1;
            } else if (type == Integer.class && raw instanceof Long n) {
                check(n >= Integer.MIN_VALUE && n <= Integer.MAX_VALUE, MAPPING);
                value = n.intValue();
            } else if (type == Float.class && raw instanceof Double d) {
                check(Float.isFinite(d.floatValue()) && (d == 0 || d.floatValue() != 0), MAPPING);
                value = d.floatValue();
            } else if (type.isEnum() && raw instanceof String s) {
                value = Arrays.stream(type.getEnumConstants()).filter(e -> ((Enum<?>) e).name().equals(s))
                        .findFirst().orElseThrow(() -> new DbFailure(MAPPING));
            } else if (type == UUID.class && raw instanceof String s) {
                try {
                    value = UUID.fromString(s);
                    check(value.toString().equalsIgnoreCase(s), MAPPING);
                } catch (IllegalArgumentException bad) {
                    throw new DbFailure(MAPPING);
                }
            } else if (raw instanceof byte[] bytes) value = bytes.clone();
            parameter(value);
            return value;
        }
    }

    final Class<R> type;
    final List<Column> columns;
    final List<Column> keys;
    final String names;
    private final Constructor<R> constructor;

    RowMapping(Class<R> type) {
        check(type.isRecord() && type.getTypeParameters().length == 0, SCHEMA);
        this.type = type;
        var items = type.getRecordComponents();
        var seen = new HashSet<String>();
        var signature = new Class<?>[items.length];
        var list = new ArrayList<Column>();
        for (var item : items) {
            var meta = item.getAnnotation(DbColumn.class);
            String name = identifier(meta == null || meta.name().isEmpty()
                    ? item.getName().toLowerCase(Locale.ROOT) : meta.name());
            check(seen.add(name), SCHEMA);
            Class<?> raw = signature[list.size()] = item.getType();
            boolean nullable = meta != null && meta.nullable();
            check(!nullable || !raw.isPrimitive(), SCHEMA);
            var column = new Column(name, BOXED.getOrDefault(raw, raw), item.getAccessor(),
                    meta != null && meta.primaryKey(), nullable, meta != null && meta.unique(),
                    meta == null ? Double.NEGATIVE_INFINITY : meta.min(),
                    meta == null ? Double.POSITIVE_INFINITY : meta.max(),
                    meta == null || meta.defaultValue().equals("\0") ? null : meta.defaultValue());
            column.validate();
            list.add(column);
        }
        columns = List.copyOf(list);
        keys = columns.stream().filter(Column::key).toList();
        names = names(columns);
        try {
            constructor = type.getConstructor(signature);
            check(constructor.canAccess(null), SCHEMA);
        } catch (NoSuchMethodException failure) {
            throw new DbFailure(SCHEMA);
        }
    }

    static String names(List<Column> fields) {
        return fields.stream().map(Column::sql).collect(Collectors.joining(", "));
    }

    Column column(String name) {
        return columns.stream().filter(c -> c.name.equals(name)).findFirst().orElseThrow(() -> new DbFailure(PARAMETERS));
    }

    Object[] encode(R row) {
        check(type.isInstance(row), MAPPING);
        Object[] args = new Object[columns.size()];
        try {
            for (int i = 0; i < columns.size(); i++) {
                var field = columns.get(i);
                args[i] = field.parameter(field.accessor.invoke(row));
            }
        } catch (ReflectiveOperationException failure) {
            throw new DbFailure(MAPPING);
        }
        return args;
    }

    List<R> decode(Sqlite.Rows rows) {
        check(rows.columns().size() == columns.size(), MAPPING);
        var positions = new int[columns.size()];
        for (int i = 0; i < positions.length; i++) {
            positions[i] = rows.columns().indexOf(columns.get(i).name);
            check(positions[i] >= 0, MAPPING);
        }
        var result = new ArrayList<R>();
        try {
            for (var row : rows.data()) {
                Object[] args = new Object[positions.length];
                for (int i = 0; i < args.length; i++) args[i] = columns.get(i).convert(row[positions[i]]);
                R value = constructor.newInstance(args);
                encode(value);
                result.add(value);
            }
        } catch (ReflectiveOperationException failure) {
            throw new DbFailure(MAPPING);
        }
        return List.copyOf(result);
    }
}
