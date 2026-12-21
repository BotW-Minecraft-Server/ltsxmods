package link.botwmcs.ltsxcore.api.config;

import java.util.function.Supplier;

/** 按本服和当前模组隔离的配置入口。仅在自己的 onStart 中请求。 */
public interface ModuleConfig {
    /** 同一键和类型复用实例。仅在文件确认缺失时调用默认工厂。 */
    <T> Config<T> request(String key, Class<T> type, Supplier<T> defaults);
}
