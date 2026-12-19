package link.botwmcs.ltsxcore.api.command;

import link.botwmcs.ltsxcore.api.module.ModuleLifecycle;

/** 只在所属模块的 register 回调中登记命令。每次重建命令树都会重新调用 build。 */
@FunctionalInterface
public interface ModuleCommands<M extends ModuleLifecycle> {
    /** path 是 {@code /ltsx <modId>} 后的单个字面量，例如 status。参数和补全由原生子树提供。 */
    void command(String path, CommandPolicy policy, CommandBuild<M> build);
}
