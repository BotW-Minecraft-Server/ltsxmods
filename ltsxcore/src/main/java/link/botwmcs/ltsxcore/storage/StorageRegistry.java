package link.botwmcs.ltsxcore.storage;

import link.botwmcs.ltsxcore.api.storage.BlockEntityStorage;
import link.botwmcs.ltsxcore.api.storage.ChunkStorage;
import link.botwmcs.ltsxcore.api.storage.DimensionStorage;
import link.botwmcs.ltsxcore.api.storage.EntityStorage;
import link.botwmcs.ltsxcore.api.storage.GlobalStorage;
import link.botwmcs.ltsxcore.api.storage.PlayerDeathPolicy;
import link.botwmcs.ltsxcore.api.storage.PlayerStorage;
import link.botwmcs.ltsxcore.api.storage.Storage;
import link.botwmcs.ltsxcore.api.storage.StorageDefinition;
import link.botwmcs.ltsxcore.api.storage.StorageKey;
import link.botwmcs.ltsxcore.api.storage.StorageRegistration;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;

/** 每模块一份进程级定义。工厂只捕获声明，不引用开服对象。 */
public final class StorageRegistry implements StorageRegistration {
    private final String owner;
    private Runnable checkOpen;
    private Function<String, IllegalStateException> reject;
    private final Set<String> ids = new HashSet<>();
    private final List<RawStorage> stores = new ArrayList<>();
    final EnumMap<StorageScope, Integer> counts = new EnumMap<>(StorageScope.class);

    public StorageRegistry(String owner, Runnable checkOpen, Function<String, IllegalStateException> reject) {
        this.owner = owner;
        this.checkOpen = checkOpen;
        this.reject = reject;
    }

    /** 在模块声明结束后断开登记回调，避免长期持有构树状态和初始化线程。 */
    public void freeze() {
        checkOpen = null;
        reject = null;
        ids.clear();
    }

    public void install() {
        if (checkOpen != null) throw new IllegalStateException(owner + ": declarations still open");
        stores.forEach(RawStorage::install);
        stores.clear();
    }

    record Key<S extends Storage<?, ?>>(StorageRegistry registry, Identifier id,
                                       Function<StorageSession, S> factory) implements StorageKey<S> {}

    private <T, S extends Storage<?, ?>> StorageKey<S> register(StorageScope scope, StorageDefinition<T> definition,
                                                    BiFunction<StorageSession, RawStorage, S> bind) {
        if (checkOpen == null) {
            throw new IllegalStateException(owner + ": storage declaration outside register(): " + scope
                    + " " + (definition == null ? "<missing>" : definition.id()));
        }
        checkOpen.run();
        if (definition == null) throw reject.apply("Missing storage definition: " + scope);
        var id = definition.id();
        // a 和 a.dat/b 不能同时映射为文件与目录。避免目录穿越及这种前缀冲突。
        if (!id.getNamespace().equals(owner) || id.getPath().contains(".dat/")
                || !id.getPath().matches("[a-z0-9_-][a-z0-9_.-]*(/[a-z0-9_-][a-z0-9_.-]*)*")) {
            throw reject.apply("Invalid storage id: " + id);
        }
        if (scope != StorageScope.PLAYER && definition.deathPolicy() != PlayerDeathPolicy.CLEAR) {
            throw reject.apply("Death policy requires player storage: " + id);
        }
        if (!ids.add(scope.key + "/" + id)) throw reject.apply("Duplicate storage: " + scope + " " + id);
        var store = new RawStorage(id, scope, definition.deathPolicy());
        stores.add(store);
        counts.merge(scope, 1, Integer::sum);
        return new Key<>(this, id, session -> bind.apply(session, store));
    }

    @Override public <T> StorageKey<GlobalStorage<T>> global(StorageDefinition<T> definition) {
        class View extends BoundStorage<MinecraftServer, T> implements GlobalStorage<T> {
            View(StorageSession session, RawStorage raw) { super(session, raw, definition); }
        }
        return register(StorageScope.GLOBAL, definition, View::new);
    }

    @Override public <T> StorageKey<DimensionStorage<T>> dimension(StorageDefinition<T> definition) {
        class View extends BoundStorage<ServerLevel, T> implements DimensionStorage<T> {
            View(StorageSession session, RawStorage raw) { super(session, raw, definition); }
        }
        return register(StorageScope.DIMENSION, definition, View::new);
    }

    @Override public <T> StorageKey<PlayerStorage<T>> player(StorageDefinition<T> definition) {
        class View extends BoundStorage<ServerPlayer, T> implements PlayerStorage<T> {
            View(StorageSession session, RawStorage raw) { super(session, raw, definition); }
        }
        return register(StorageScope.PLAYER, definition, View::new);
    }

    @Override public <T> StorageKey<ChunkStorage<T>> chunk(StorageDefinition<T> definition) {
        class View extends BoundStorage<LevelChunk, T> implements ChunkStorage<T> {
            View(StorageSession session, RawStorage raw) { super(session, raw, definition); }
        }
        return register(StorageScope.CHUNK, definition, View::new);
    }

    @Override public <T> StorageKey<EntityStorage<T>> entity(StorageDefinition<T> definition) {
        class View extends BoundStorage<Entity, T> implements EntityStorage<T> {
            View(StorageSession session, RawStorage raw) { super(session, raw, definition); }
        }
        return register(StorageScope.ENTITY, definition, View::new);
    }

    @Override public <T> StorageKey<BlockEntityStorage<T>> blockEntity(StorageDefinition<T> definition) {
        class View extends BoundStorage<BlockEntity, T> implements BlockEntityStorage<T> {
            View(StorageSession session, RawStorage raw) { super(session, raw, definition); }
        }
        return register(StorageScope.BLOCK_ENTITY, definition, View::new);
    }
}
