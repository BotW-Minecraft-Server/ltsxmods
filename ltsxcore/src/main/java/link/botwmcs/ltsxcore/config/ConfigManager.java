package link.botwmcs.ltsxcore.config;

import link.botwmcs.ltsxcore.api.config.Config;
import link.botwmcs.ltsxcore.api.config.ConfigUpdate;
import link.botwmcs.ltsxcore.api.config.ModuleConfig;
import link.botwmcs.ltsxcore.config.ConfigFiles.Key;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** 每轮开服独立持有实例和编解码器。模块只拿到绑定自身身份的入口。 */
public final class ConfigManager implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger("ltsxcore/config");

    private enum Phase { START, READY, RUNNING, STOP, CLOSED }

    private final UUID serverId;
    private final ConfigFiles files;
    private final Map<Key, Handle<?>> handles = new HashMap<>();
    private final Map<Class<?>, ConfigSchema.Node> schemas = new HashMap<>();
    private Thread thread = Thread.currentThread();
    private Phase phase = Phase.START;
    private String callback;
    private boolean preparing;

    public ConfigManager(UUID serverId, Path configDir) {
        this(serverId, new ConfigFiles(configDir));
    }

    ConfigManager(UUID serverId, ConfigFiles files) {
        this.serverId = serverId;
        this.files = files;
    }

    public void onStart(String module, Consumer<ModuleConfig> action) {
        invoke(module, Phase.START, () -> action.accept(new View(module)));
    }

    public void onReady(String module, Runnable action) {
        invoke(module, Phase.READY, action);
    }

    public void start() {
        checkThread();
        if (callback != null || phase != Phase.START && phase != Phase.READY) {
            throw new IllegalStateException("Invalid config startup");
        }
        phase = Phase.RUNNING;
    }

    public void onStopping(String module, Runnable action) {
        invoke(module, Phase.STOP, action);
    }

    private void invoke(String module, Phase next, Runnable action) {
        checkThread();
        boolean allowed = switch (next) {
            case START -> phase == Phase.START;
            case READY -> phase == Phase.START || phase == Phase.READY;
            case STOP -> phase == Phase.RUNNING || phase == Phase.STOP;
            default -> false;
        };
        if (callback != null || !allowed) throw new IllegalStateException("Invalid config callback");
        phase = next;
        callback = module;
        try {
            action.run();
        } finally {
            callback = null;
        }
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Inactive or off-thread config: " + serverId);
    }

    private void checkOwner(String module) {
        checkThread();
        if (!module.equals(callback)) throw new IllegalStateException("Outside config callback for " + module);
        if (preparing) throw new IllegalStateException("Recursive config operation for " + module);
    }

    private final class View implements ModuleConfig {
        private final String module;

        View(String module) {
            this.module = module;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> Config<T> request(String key, Class<T> type, Supplier<T> defaults) {
            checkOwner(module);
            if (phase != Phase.START) throw new IllegalStateException("Config request outside onStart: " + module);
            Key id = new Key(module, key);
            Objects.requireNonNull(type);
            Objects.requireNonNull(defaults);
            var existing = handles.get(id);
            if (existing != null) {
                if (existing.type != type) throw new IllegalArgumentException("Conflicting config declaration: " + id);
                return (Config<T>) existing;
            }
            preparing = true;
            try {
                ConfigSchema.Node schema;
                try {
                    schema = schemas.computeIfAbsent(type, ConfigSchema::compile);
                } catch (ConfigProblem error) {
                    report(id, "declaration", error);
                    throw new IllegalArgumentException("Invalid config declaration " + id + " " + error.getMessage());
                }
                var handle = new Handle<>(id, type, new ConfigCodec<>(type, schema));
                handle.load(defaults);
                handles.put(id, handle);
                return handle;
            } finally {
                preparing = false;
            }
        }
    }

    private final class Handle<T> implements Config<T> {
        private final Key key;
        private final Class<T> type;
        private ConfigCodec<T> codec;
        private ConfigCodec.Snapshot<T> current;

        Handle(Key key, Class<T> type, ConfigCodec<T> codec) {
            this.key = key;
            this.type = type;
            this.codec = codec;
        }

        void load(Supplier<T> defaults) {
            String stage = "read";
            try {
                var source = files.read(key);
                if (source.isPresent()) {
                    stage = "decode";
                    current = codec.decode(source.get());
                } else {
                    stage = "defaults";
                    T value = defaults.get();
                    stage = "validate";
                    var candidate = codec.prepare(value);
                    stage = "create";
                    files.save(key, candidate.json(), true);
                    current = candidate;
                }
            } catch (IOException | RuntimeException failure) {
                report(key, stage, failure);
            }
        }

        @Override
        public Optional<T> value() {
            checkThread();
            if (phase != Phase.RUNNING && !key.module().equals(callback)) {
                throw new IllegalStateException("Outside config scope: " + key);
            }
            return current == null ? Optional.empty() : Optional.of(current.value());
        }

        @Override
        public ConfigUpdate update(T next) {
            checkOwner(key.module());
            if (phase != Phase.START && phase != Phase.STOP) {
                throw new IllegalStateException("Config update outside onStart or onStopping: " + key);
            }
            if (current == null) return ConfigUpdate.failed("update", "$", "UNAVAILABLE");
            String stage = "validate";
            preparing = true;
            try {
                var candidate = codec.prepare(next);
                if (candidate.json().equals(current.json())) return ConfigUpdate.UNCHANGED;
                stage = "replace";
                files.save(key, candidate.json(), false);
                current = candidate;
                return ConfigUpdate.APPLIED;
            } catch (IOException | RuntimeException failure) {
                return report(key, stage, failure);
            } finally {
                preparing = false;
            }
        }

        void invalidate() {
            current = null;
            codec = null;
        }
    }

    private ConfigUpdate report(Key key, String stage, Exception error) {
        String path = error instanceof ConfigProblem problem ? problem.path : "$";
        String reason = error instanceof ConfigProblem problem ? problem.reason : error.getClass().getSimpleName();
        LOGGER.warn("server={} module={} key={} stage={} path={} reason={}",
                serverId, key.module(), key.name(), stage, path, reason);
        return ConfigUpdate.failed(stage, path, reason);
    }

    @Override
    public void close() {
        if (phase == Phase.CLOSED) return;
        checkThread();
        phase = Phase.CLOSED;
        thread = null;
        handles.values().forEach(Handle::invalidate);
        handles.clear();
        schemas.clear();
    }
}
