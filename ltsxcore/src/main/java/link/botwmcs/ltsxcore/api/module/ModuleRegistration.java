package link.botwmcs.ltsxcore.api.module;

import link.botwmcs.ltsxcore.api.accessory.AccessoryRegistration;
import link.botwmcs.ltsxcore.api.command.ModuleCommands;
import link.botwmcs.ltsxcore.api.networking.NetworkRegistration;
import link.botwmcs.ltsxcore.api.permission.PermissionRegistration;
import link.botwmcs.ltsxcore.api.storage.StorageRegistration;

import java.util.function.Supplier;

/** 只在当前模块的 {@link LtsxModule#register} 回调内可写。 */
public interface ModuleRegistration {
    /** 登记布局、饰品和本服行为工厂。 */
    AccessoryRegistration accessories();

    /** 登记本模块的原版持久化数据定义，返回的键按服绑定。 */
    StorageRegistration storage();

    /** 在声明期登记本模块的 Play 消息。 */
    NetworkRegistration networking();

    /** 在当前声明回调中登记本模块拥有的权限节点。 */
    PermissionRegistration permissions();

    /**
     * 必须且只能登记一次。工厂每次返回一个新对象，例如 {@code AssistantRuntime::new}。
     * 在 onStart 中获取需要关闭的资源，以便初始化中断时仍能执行 onStop。
     * 如需声明命令，用返回的入口将处理器绑定到同一工厂创建的本服对象。
     */
    <M extends ModuleLifecycle> ModuleCommands<M> lifecycle(Supplier<M> factory);
}
