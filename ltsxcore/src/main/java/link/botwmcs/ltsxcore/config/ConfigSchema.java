package link.botwmcs.ltsxcore.config;

import link.botwmcs.ltsxcore.api.config.ConfigCategory;
import link.botwmcs.ltsxcore.api.config.ConfigColor;
import link.botwmcs.ltsxcore.api.config.ConfigEntry;
import link.botwmcs.ltsxcore.api.config.ConfigRange;
import link.botwmcs.ltsxcore.api.config.DoubleRange;
import link.botwmcs.ltsxcore.api.config.IntRange;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 每个声明类型只解析一次。Field 是纯数据，反射入口只保留在内部编解码树上。 */
final class ConfigSchema {
    enum Kind { BOOLEAN, INT, LONG, FLOAT, DOUBLE, STRING, ENUM, COLOR, INT_RANGE, DOUBLE_RANGE, LIST, CATEGORY }

    record Bounds(BigDecimal min, BigDecimal max) {
        void check(BigDecimal value, String path) {
            if (value.compareTo(min) < 0 || value.compareTo(max) > 0) throw new ConfigProblem(path, "OUT_OF_RANGE");
        }
    }

    record Field(String key, String path, int order, Kind kind, String name, String description,
                 String unit, Bounds bounds, List<String> choices, List<Field> children) {}

    record Node(Field field, Class<?> type, Constructor<?> constructor, List<Method> accessors,
                List<Node> children) {
        Kind kind() { return field.kind(); }
    }

    private static final Map<Class<?>, Kind> SCALARS = Map.of(
            Boolean.class, Kind.BOOLEAN, Integer.class, Kind.INT, Long.class, Kind.LONG,
            Float.class, Kind.FLOAT, Double.class, Kind.DOUBLE, String.class, Kind.STRING);
    private static final Map<Class<?>, Class<?>> BOXED = Map.of(
            boolean.class, Boolean.class, int.class, Integer.class, long.class, Long.class,
            float.class, Float.class, double.class, Double.class);

    static Node compile(Class<?> root) {
        if (!root.isRecord() || root == IntRange.class || root == DoubleRange.class) {
            throw new ConfigProblem("$", "EXPECTED_ROOT_RECORD");
        }
        return describe(root, null, "$", 0, null, new HashSet<>());
    }

    static String child(String path, String key) {
        return path.equals("$") ? key : path + "." + key;
    }

    private static Node describe(Type declaration, RecordComponent component, String path, int order,
                                 Bounds inherited, Set<Class<?>> stack) {
        var entry = component == null ? null : component.getAnnotation(ConfigEntry.class);
        var category = component == null ? null : component.getAnnotation(ConfigCategory.class);
        var range = component == null ? null : component.getAnnotation(ConfigRange.class);
        boolean color = component != null && component.isAnnotationPresent(ConfigColor.class);
        String key = component == null ? "" : component.getName();
        String name = entry != null ? entry.name() : category != null ? category.name() : "";
        String description = entry != null ? entry.description() : category != null ? category.description() : "";
        String unit = entry == null ? "" : entry.unit();

        Class<?> type;
        Kind kind;
        Type element = null;
        if (declaration instanceof ParameterizedType p && p.getRawType() == List.class) {
            type = List.class;
            kind = Kind.LIST;
            element = p.getActualTypeArguments()[0];
        } else if (declaration instanceof Class<?> raw) {
            type = BOXED.getOrDefault(raw, raw);
            if (type == IntRange.class) kind = Kind.INT_RANGE;
            else if (type == DoubleRange.class) kind = Kind.DOUBLE_RANGE;
            else if (type.isEnum()) kind = Kind.ENUM;
            else if (type.isRecord()) kind = Kind.CATEGORY;
            else if (SCALARS.containsKey(type) && (component == null || raw.isPrimitive() || raw == String.class)) {
                kind = SCALARS.get(type);
            } else throw new ConfigProblem(path, "UNSUPPORTED_TYPE");
        } else throw new ConfigProblem(path, "UNRESOLVED_TYPE");

        if (color) {
            if (declaration != int.class || range != null) throw new ConfigProblem(path, "INVALID_COLOR_ANNOTATION");
            kind = Kind.COLOR;
        }
        if (category != null && kind != Kind.CATEGORY || entry != null && kind == Kind.CATEGORY) {
            throw new ConfigProblem(path, "INVALID_CATEGORY_ANNOTATION");
        }
        Bounds bounds = range == null ? inherited : bounds(range, kind, path);
        var choices = kind == Kind.ENUM
                ? Arrays.stream(type.getEnumConstants()).map(item -> ((Enum<?>) item).name()).toList()
                : List.<String>of();
        var children = new ArrayList<Node>();
        var accessors = new ArrayList<Method>();
        Constructor<?> constructor = null;
        if (kind == Kind.LIST) {
            children.add(describe(element, null, path + "[]", 0, null, stack));
        } else if (type.isRecord()) {
            if (!Modifier.isPublic(type.getModifiers()) || type.getTypeParameters().length != 0) {
                throw new ConfigProblem(path, "EXPECTED_PUBLIC_RECORD");
            }
            if (!stack.add(type)) throw new ConfigProblem(path, "CYCLIC_DECLARATION");
            var fields = type.getRecordComponents();
            var signature = new Class<?>[fields.length];
            for (int i = 0; i < fields.length; i++) {
                var field = fields[i];
                signature[i] = field.getType();
                accessors.add(field.getAccessor());
                // IntRange 和 DoubleRange 的限制同时应用于 min 和 max。
                children.add(describe(field.getGenericType(), field, child(path, field.getName()), i, bounds, stack));
            }
            stack.remove(type);
            try {
                constructor = type.getConstructor(signature);
                if (!constructor.canAccess(null)) throw new ConfigProblem(path, "INACCESSIBLE_RECORD");
            } catch (NoSuchMethodException failure) {
                throw new ConfigProblem(path, "MISSING_CONSTRUCTOR");
            }
        }
        var field = new Field(key, path, order, kind, name.isEmpty() ? key : name, description, unit, bounds,
                choices, children.stream().map(Node::field).toList());
        return new Node(field, type, constructor, List.copyOf(accessors), List.copyOf(children));
    }

    private static Bounds bounds(ConfigRange range, Kind kind, String path) {
        boolean integral = switch (kind) {
            case INT, LONG, INT_RANGE -> true;
            case FLOAT, DOUBLE, DOUBLE_RANGE -> false;
            default -> throw new ConfigProblem(path, "INVALID_RANGE_ANNOTATION");
        };
        double min = range.min(), max = range.max();
        if (!Double.isFinite(min) || !Double.isFinite(max) || min > max) {
            throw new ConfigProblem(path, "INVALID_BOUNDS");
        }
        if (integral && (min != Math.rint(min) || max != Math.rint(max))) {
            throw new ConfigProblem(path, "FRACTIONAL_BOUNDS");
        }
        return new Bounds(BigDecimal.valueOf(min), BigDecimal.valueOf(max));
    }
}
