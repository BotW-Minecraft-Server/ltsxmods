package link.botwmcs.ltsxcore.api.config;

import java.util.Optional;

/** 当前开服有效的配置句柄。只在服务器线程使用，停服和启动回滚后失效。 */
public interface Config<T> {
    /** 只读内存。首次加载或创建失败时为空。 */
    Optional<T> value();

    /** 在自己的 onStart 或正常 onStopping 提交完整值，写入成功后才切换内存值。 */
    ConfigUpdate update(T next);
}
