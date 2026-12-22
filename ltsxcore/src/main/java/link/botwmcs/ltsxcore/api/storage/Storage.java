package link.botwmcs.ltsxcore.api.storage;

import java.util.function.UnaryOperator;

/**
 * 仅在本服服务器线程的运行期使用。读操作不创建目标或加载区块，已有旧记录按需迁移。
 * 值通过模块的 Codec 隔离。同模块回调内嵌套访问返回 BUSY。损坏或版本不兼容时拒绝覆盖及删除。
 * 活动期跨线程调用抛出 IllegalStateException，失效目标或已停止的句柄返回 UNAVAILABLE。
 */
public interface Storage<O, T> {
    StorageResult<T> find(O target);

    /** 仅确认缺失时返回成功的 false。 */
    StorageResult<Boolean> has(O target);

    StorageResult<T> getOrCreate(O target);

    /** 直接创建或替换，已有记录必须可正常读取。 */
    StorageResult<T> set(O target, T value);

    /** 更新已有值。缺失返回 MISSING，先显式调用 getOrCreate 完成初始化。 */
    StorageResult<T> update(O target, UnaryOperator<T> updater);

    /** 成功时返回是否移除了记录。 */
    StorageResult<Boolean> remove(O target);
}
