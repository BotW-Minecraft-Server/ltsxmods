package link.botwmcs.ltsxcore.api.storage;

import net.minecraft.resources.Identifier;

/** 声明期签发的类型化键。只携带定义，运行期通过本模块的 ModuleStorage 绑定。 */
public interface StorageKey<S extends Storage<?, ?>> {
    Identifier id();
}
