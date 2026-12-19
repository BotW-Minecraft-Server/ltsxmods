package link.botwmcs.ltsxcore.api.module;

/** 无状态的 Fabric {@code ltsx:module} 入口。每个进程只声明一次，不在此获取服务器资源。 */
@FunctionalInterface
public interface LtsxModule {
    void register(ModuleRegistration registration);
}
