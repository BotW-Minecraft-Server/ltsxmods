package link.botwmcs.ltsxcore.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import link.botwmcs.ltsxcore.config.ConfigSchema.Kind;
import link.botwmcs.ltsxcore.config.ConfigSchema.Node;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** 只用 Gson 处理 JSON 语法，按已校验的记录组件类型读写，不绕过模块构造器。 */
final class ConfigCodec<T> {
    private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    private static final Pattern COLOR = Pattern.compile("#[0-9a-fA-F]{6}");

    record Snapshot<T>(T value, String json) {}

    private final Class<T> type;
    private final Node root;

    ConfigCodec(Class<T> type, Node root) {
        this.type = type;
        this.root = root;
    }

    Snapshot<T> decode(String source) {
        try (var reader = new JsonReader(new StringReader(source))) {
            reader.setStrictness(Strictness.STRICT);
            Object parsed = read(root, reader, "$");
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new ConfigProblem("$", "TRAILING_DATA");
            // 所有字段通过检查后才从内到外构造，随后复核构造器实际返回的内容。
            return snapshot(type.cast(construct(root, parsed, "$")), false);
        } catch (IOException failure) {
            throw new ConfigProblem("$", "INVALID_JSON");
        }
    }

    Snapshot<T> prepare(T value) {
        return snapshot(value, true);
    }

    private Snapshot<T> snapshot(T value, boolean allowCopy) {
        var encoder = new Encoder();
        String json = JSON.toJson(encoder.write(root, value, "$")) + "\n";
        if (encoder.copyAt == null) return new Snapshot<>(value, json);
        // 模块传入可变集合时，用不可变列表重建。规范构造器也必须保留不可变性。
        if (!allowCopy) throw new ConfigProblem(encoder.copyAt, "MUTABLE_RECORD_LIST");
        return decode(json);
    }

    private static Object read(Node node, JsonReader reader, String path) {
        try {
            var token = reader.peek();
            if (token == JsonToken.NULL) throw new ConfigProblem(path, "NULL_VALUE");
            return switch (node.kind()) {
                case CATEGORY, INT_RANGE, DOUBLE_RANGE -> {
                    expect(token, JsonToken.BEGIN_OBJECT, path);
                    reader.beginObject();
                    var values = new Object[node.children().size()];
                    while (reader.hasNext()) {
                        String key = reader.nextName();
                        Node field = node.children().stream().filter(f -> f.field().key().equals(key)).findFirst()
                                .orElseThrow(() -> new ConfigProblem(path, "UNKNOWN_FIELD"));
                        int index = field.field().order();
                        String name = ConfigSchema.child(path, key);
                        if (values[index] != null) throw new ConfigProblem(name, "DUPLICATE_FIELD");
                        values[index] = read(field, reader, name);
                    }
                    reader.endObject();
                    for (var child : node.children()) {
                        if (values[child.field().order()] == null) {
                            throw new ConfigProblem(ConfigSchema.child(path, child.field().key()), "MISSING_FIELD");
                        }
                    }
                    if (node.kind() != Kind.CATEGORY &&
                            ((Number) values[0]).doubleValue() > ((Number) values[1]).doubleValue()) {
                        throw new ConfigProblem(path, "REVERSED_INTERVAL");
                    }
                    yield values;
                }
                case LIST -> {
                    expect(token, JsonToken.BEGIN_ARRAY, path);
                    reader.beginArray();
                    var items = new ArrayList<>();
                    while (reader.hasNext()) {
                        items.add(read(node.children().getFirst(), reader, path + "[" + items.size() + "]"));
                    }
                    reader.endArray();
                    yield items;
                }
                case BOOLEAN -> {
                    expect(token, JsonToken.BOOLEAN, path);
                    yield reader.nextBoolean();
                }
                case STRING, ENUM, COLOR -> {
                    expect(token, JsonToken.STRING, path);
                    String text = reader.nextString();
                    if (node.kind() == Kind.COLOR) {
                        if (!COLOR.matcher(text).matches()) throw new ConfigProblem(path, "INVALID_RGB");
                        yield Integer.parseInt(text, 1, 7, 16);
                    }
                    if (node.kind() == Kind.ENUM) {
                        int index = node.field().choices().indexOf(text);
                        if (index < 0) throw new ConfigProblem(path, "UNKNOWN_ENUM");
                        yield node.type().getEnumConstants()[index];
                    }
                    checkString(text, path);
                    yield text;
                }
                case INT, LONG, FLOAT, DOUBLE -> {
                    expect(token, JsonToken.NUMBER, path);
                    yield parseNumber(node, reader.nextString(), path);
                }
            };
        } catch (IOException failure) {
            throw new ConfigProblem(path, "INVALID_JSON");
        }
    }

    private static void expect(JsonToken actual, JsonToken expected, String path) {
        if (actual != expected) throw new ConfigProblem(path, "WRONG_TYPE");
    }

    private static void checkString(String text, String path) {
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(text)) throw new ConfigProblem(path, "INVALID_TEXT");
    }

    private static Number parseNumber(Node node, String text, String path) {
        try {
            var input = new BigDecimal(text);
            var bounds = node.field().bounds();
            if (bounds != null) bounds.check(input, path);
            Number value = switch (node.kind()) {
                case INT -> Integer.valueOf(text);
                case LONG -> Long.valueOf(text);
                case FLOAT -> Float.valueOf(text);
                case DOUBLE -> Double.valueOf(text);
                default -> throw new AssertionError(node.kind());
            };
            if ((value instanceof Float || value instanceof Double) && input.signum() != 0 && value.doubleValue() == 0) {
                throw new ConfigProblem(path, "NUMBER_UNDERFLOW");
            }
            checkNumber(node, value, path);
            return value;
        } catch (NumberFormatException failure) {
            throw new ConfigProblem(path, "INVALID_NUMBER");
        }
    }

    private static void checkNumber(Node node, Number value, String path) {
        if (value instanceof Float f && !Float.isFinite(f) || value instanceof Double d && !Double.isFinite(d)) {
            throw new ConfigProblem(path, "NON_FINITE");
        }
        var bounds = node.field().bounds();
        if (bounds != null) bounds.check(new BigDecimal(value.toString()), path);
    }

    private static Object construct(Node node, Object parsed, String path) {
        if (node.kind() == Kind.LIST) {
            var elements = new ArrayList<>();
            for (Object item : (List<?>) parsed) {
                elements.add(construct(node.children().getFirst(), item, path + "[" + elements.size() + "]"));
            }
            return List.copyOf(elements);
        }
        if (node.constructor() == null) return parsed;
        var values = (Object[]) parsed;
        for (int i = 0; i < values.length; i++) {
            Node child = node.children().get(i);
            values[i] = construct(child, values[i], ConfigSchema.child(path, child.field().key()));
        }
        try {
            return node.constructor().newInstance(values);
        } catch (ReflectiveOperationException failure) {
            throw new ConfigProblem(path, "CONSTRUCTOR_REJECTED");
        }
    }

    private static final class Encoder {
        private String copyAt;

        JsonElement write(Node node, Object value, String path) {
            if (value == null) throw new ConfigProblem(path, "NULL_VALUE");
            if (!node.type().isInstance(value)) throw new ConfigProblem(path, "WRONG_TYPE");
            return switch (node.kind()) {
                case BOOLEAN -> new JsonPrimitive((Boolean) value);
                case STRING -> {
                    checkString((String) value, path);
                    yield new JsonPrimitive((String) value);
                }
                case ENUM -> new JsonPrimitive(((Enum<?>) value).name());
                case COLOR -> {
                    int color = (Integer) value;
                    if (color < 0 || color > 0xFFFFFF) throw new ConfigProblem(path, "INVALID_RGB");
                    yield new JsonPrimitive(String.format(Locale.ROOT, "#%06X", color));
                }
                case INT, LONG, FLOAT, DOUBLE -> {
                    checkNumber(node, (Number) value, path);
                    yield new JsonPrimitive((Number) value);
                }
                case LIST -> {
                    var list = (List<?>) value;
                    var array = new JsonArray();
                    for (Object item : list) {
                        array.add(write(node.children().getFirst(), item, path + "[" + array.size() + "]"));
                    }
                    if (List.copyOf(list) != list) copyAt = path;
                    yield array;
                }
                case CATEGORY, INT_RANGE, DOUBLE_RANGE -> {
                    var object = new JsonObject();
                    for (Node child : node.children()) {
                        String key = child.field().key();
                        String fieldPath = ConfigSchema.child(path, key);
                        try {
                            Object item = node.accessors().get(child.field().order()).invoke(value);
                            object.add(key, write(child, item, fieldPath));
                        } catch (ReflectiveOperationException failure) {
                            throw new ConfigProblem(fieldPath, "ACCESSOR_FAILED");
                        }
                    }
                    yield object;
                }
            };
        }
    }
}
