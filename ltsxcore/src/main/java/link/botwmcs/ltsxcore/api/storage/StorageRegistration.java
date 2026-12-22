package link.botwmcs.ltsxcore.api.storage;

/** 仅在所属模块的 register 回调内登记。每个作用域内的资源 ID 必须唯一。 */
public interface StorageRegistration {
    <T> StorageKey<GlobalStorage<T>> global(StorageDefinition<T> definition);
    <T> StorageKey<DimensionStorage<T>> dimension(StorageDefinition<T> definition);
    <T> StorageKey<PlayerStorage<T>> player(StorageDefinition<T> definition);
    <T> StorageKey<ChunkStorage<T>> chunk(StorageDefinition<T> definition);
    <T> StorageKey<EntityStorage<T>> entity(StorageDefinition<T> definition);
    <T> StorageKey<BlockEntityStorage<T>> blockEntity(StorageDefinition<T> definition);
}
