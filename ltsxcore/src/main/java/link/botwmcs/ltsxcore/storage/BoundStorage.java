package link.botwmcs.ltsxcore.storage;

import com.mojang.serialization.DynamicOps;
import link.botwmcs.ltsxcore.api.storage.Storage;
import link.botwmcs.ltsxcore.api.storage.StorageDefinition;
import link.botwmcs.ltsxcore.api.storage.StorageResult;
import link.botwmcs.ltsxcore.api.storage.StorageResult.Status;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.EndTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.EnumSet;
import java.util.Objects;
import java.util.function.UnaryOperator;

import static link.botwmcs.ltsxcore.api.storage.StorageResult.Status.*;

/** 只保留本服句柄与定义。每次操作从当前对象读出副本，全部检查通过后才替换原记录。 */
abstract class BoundStorage<O, T> implements Storage<O, T> {
    private static final Logger LOGGER = LoggerFactory.getLogger(BoundStorage.class);
    private enum Operation { FIND, CREATE, SET, UPDATE, REMOVE }

    private final StorageSession session;
    private final RawStorage backend;
    private final StorageDefinition<T> schema;
    private final EnumSet<Status> reported = EnumSet.noneOf(Status.class);

    BoundStorage(StorageSession session, RawStorage backend, StorageDefinition<T> schema) {
        this.session = session;
        this.backend = backend;
        this.schema = schema;
    }

    @Override public StorageResult<T> find(O target) { return access(target, Operation.FIND, null); }
    @Override public StorageResult<Boolean> has(O target) { return present(find(target)); }
    @Override public StorageResult<T> getOrCreate(O target) { return access(target, Operation.CREATE, null); }
    @Override public StorageResult<T> set(O target, T value) { return access(target, Operation.SET, old -> value); }
    @Override public StorageResult<T> update(O target, UnaryOperator<T> updater) {
        return access(target, Operation.UPDATE, Objects.requireNonNull(updater));
    }
    @Override public StorageResult<Boolean> remove(O target) { return present(access(target, Operation.REMOVE, null)); }

    private StorageResult<Boolean> present(StorageResult<T> result) {
        return switch (result.status()) {
            case OK -> StorageResult.success(true);
            case MISSING -> StorageResult.success(false);
            default -> StorageResult.failure(result.status());
        };
    }

    private StorageResult<T> access(O target, Operation operation, @Nullable UnaryOperator<T> change) {
        var server = session.current();
        if (server == null || !backend.scope.current(server, target)) return StorageResult.failure(UNAVAILABLE);
        if (session.busy) return StorageResult.failure(BUSY);
        session.busy = true;
        try {
            return new Access(server).run(target, operation, change);
        } finally {
            session.busy = false;
        }
    }

    private final class Access {
        private final MinecraftServer server;
        private final DynamicOps<Tag> ops;
        private final StorageMetrics metrics = session.metrics(backend.scope);
        private Status stage = CORRUPT;
        private int version;
        private long started;
        private boolean migrating;

        Access(MinecraftServer server) {
            this.server = server;
            ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        }

        StorageResult<T> run(O target, Operation operation, @Nullable UnaryOperator<T> change) {
            T value = null;
            CompoundTag replacement = null;
            boolean missing;
            try {
                var raw = backend.read(target);
                missing = raw == null;
                if (missing) {
                    if (operation != Operation.CREATE && operation != Operation.SET) return StorageResult.failure(MISSING);
                } else {
                    if (!(raw instanceof CompoundTag tag)) return fail(CORRUPT);
                    var data = payload(tag);
                    if (data == null) return fail(CORRUPT);
                    if (version > schema.version()) return fail(NEWER_VERSION);
                    if (version < schema.version()) {
                        migrating = true;
                        started = System.nanoTime();
                        stage = MIGRATION_FAILED;
                        if (schema.migration() == null || !(data instanceof CompoundTag old)) return fail(stage);
                        data = Objects.requireNonNull(schema.migration().migrate(version, schema.version(), old.copy()));
                    }
                    value = decode(data.copy());
                    if (migrating) {
                        replacement = encode(value);
                        value = decode(replacement.get("data").copy());
                    }
                }
                if (change != null || missing) {
                    stage = CALLBACK_FAILED;
                    value = change == null ? schema.defaults().get() : change.apply(value);
                    validate(value);
                    replacement = encode(value);
                    value = decode(replacement.get("data").copy());
                }
            } catch (RuntimeException failure) {
                // 模块异常和 Codec 的提示可能包含存档正文，诊断只记录阶段。
                return fail(stage);
            }
            if (session.current() != server || !backend.scope.current(server, target)) {
                return StorageResult.failure(UNAVAILABLE);
            }
            boolean remove = operation == Operation.REMOVE;
            if (remove || replacement != null) {
                backend.write(target, remove ? null : replacement);
                if (migrating) metrics.migrated(System.nanoTime() - started, true);
                if (missing) metrics.initialized();
                else if (remove || change != null) metrics.updated();
            }
            return StorageResult.success(value);
        }

        /** 缺字段和错误类型不能通过 NBT 的数值转换或缺省值变成可写记录。 */
        private @Nullable Tag payload(CompoundTag tag) {
            Tag format = tag.get("version");
            if (format == null) {
                var migration = schema.migration();
                return migration != null && migration.recognizesUnversioned(tag.copy()) ? tag : null;
            }
            if (!(format instanceof IntTag number) || number.value() < 1) return null;
            version = number.value();
            return tag.get("data");
        }

        private T decode(Tag data) {
            stage = DECODE_FAILED;
            T value = schema.codec().parse(ops, data).getOrThrow();
            validate(value);
            return value;
        }

        private void validate(T value) {
            stage = INVALID_VALUE;
            if (value == null || !schema.validate().test(value)) throw new IllegalArgumentException();
        }

        private CompoundTag encode(T value) {
            stage = ENCODE_FAILED;
            var data = schema.codec().encodeStart(ops, value).getOrThrow();
            if (data == EndTag.INSTANCE) throw new IllegalArgumentException();
            var result = new CompoundTag();
            result.putInt("version", schema.version());
            result.put("data", data.copy());
            return result;
        }

        private StorageResult<T> fail(Status status) {
            metrics.failed(status);
            if (migrating) metrics.migrated(System.nanoTime() - started, false);
            if (reported.add(status)) {
                LOGGER.warn("Storage {} {} failed: {} (version={}, expected={})",
                        backend.scope.key, schema.id(), status, version, schema.version());
            }
            return StorageResult.failure(status);
        }
    }
}
