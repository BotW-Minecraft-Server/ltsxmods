package link.botwmcs.ltsxcore.api.storage;

import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** 模块拥有的格式及转换规则。回调只操作数据，不捕获服务器，也不能产生业务副作用。 */
public record StorageDefinition<T>(Identifier id, int version, Codec<T> codec,
                                   Supplier<T> defaults, Predicate<T> validate,
                                   @Nullable StorageMigration migration, PlayerDeathPolicy deathPolicy) {
    public StorageDefinition {
        Objects.requireNonNull(id);
        Objects.requireNonNull(codec, () -> id + ": missing codec");
        Objects.requireNonNull(defaults, () -> id + ": missing default factory");
        Objects.requireNonNull(validate, () -> id + ": missing validator");
        Objects.requireNonNull(deathPolicy, () -> id + ": missing death policy");
        if (version < 1) throw new IllegalArgumentException("Invalid storage version: " + id);
    }

    public static <T> Builder<T> builder(Identifier id, Codec<T> codec) {
        return new Builder<>(id, codec);
    }

    public static final class Builder<T> {
        private final Identifier id;
        private final Codec<T> codec;
        private int version;
        private Supplier<T> defaults;
        private Predicate<T> validate = value -> true;
        private StorageMigration migration;
        private PlayerDeathPolicy deathPolicy = PlayerDeathPolicy.CLEAR;

        private Builder(Identifier id, Codec<T> codec) {
            this.id = id;
            this.codec = codec;
        }

        public Builder<T> version(int version) { this.version = version; return this; }
        public Builder<T> defaults(Supplier<T> factory) { defaults = factory; return this; }
        public Builder<T> validate(Predicate<T> check) { validate = check; return this; }
        public Builder<T> migration(StorageMigration step) { migration = step; return this; }
        /** 默认 CLEAR。仅玩家数据可以声明 KEEP。 */
        public Builder<T> deathPolicy(PlayerDeathPolicy policy) { deathPolicy = policy; return this; }

        public StorageDefinition<T> build() {
            return new StorageDefinition<>(id, version, codec, defaults, validate, migration, deathPolicy);
        }
    }
}
