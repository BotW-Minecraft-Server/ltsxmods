package link.botwmcs.ltsxcore.api.service;

import link.botwmcs.ltsxcore.api.module.ModuleRuntime;

/**
 * 由 {@link ModuleRuntime#services()} 提供，仅限所属模块在服务器线程的启动回调内使用。
 * 按显式登记的类型精确匹配。登记或绑定失败会使本次开服失败。
 */
public interface ServiceRegistry {
    /**
     * 在本模块的 onStart 中登记已创建的非空实例。每个类型在本服只能登记一次。
     * 实例的创建和关闭始终由提供模块负责。
     */
    <T> void register(Class<T> type, T instance);

    /**
     * 在本模块的 onReady 中绑定必需服务，返回提供方登记的原对象。
     * 将结果保存在本服对象中，运行期间直接调用。缺少服务时抛出 IllegalStateException。
     */
    <T> T require(Class<T> type);
}
