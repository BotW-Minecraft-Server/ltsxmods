package link.botwmcs.ltsxcore.api.storage;

/** 当前模块在本次开服中的存档入口。 */
public interface ModuleStorage {
    /** 在 onStart 绑定本模块登记的原始键，所有模块就绪后才能读写。 */
    <S extends Storage<?, ?>> S bind(StorageKey<S> key);
}
