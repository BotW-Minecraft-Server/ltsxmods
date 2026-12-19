package link.botwmcs.ltsxcore.api.module;

import net.minecraft.server.MinecraftServer;

/** 一次开服专属的模块对象。所有回调都在所属服务器线程执行。 */
public interface ModuleLifecycle {
    /** 初始化本服资源，按需登记共享实例。即使此方法中途失败，核心也会调用 onStop。 */
    default void onStart(MinecraftServer server, ModuleRuntime runtime) {}

    /** 所有模块完成 onStart 后绑定所需服务并保存引用。此时仍不能对外提供业务。 */
    default void onReady() {}

    /** 正常停服时在世界关闭前执行。此时 isRunning 已经为 false。 */
    default void onStopping() {}

    /** 释放自身资源。启动回滚时会跳过 onStopping 直接进入这里。 */
    default void onStop() {}
}
