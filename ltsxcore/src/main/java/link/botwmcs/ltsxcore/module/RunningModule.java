package link.botwmcs.ltsxcore.module;

import link.botwmcs.ltsxcore.api.module.ModuleLifecycle;
import link.botwmcs.ltsxcore.api.permission.ModulePermissions;
import link.botwmcs.ltsxcore.permission.PermissionSession;

/** 核心内部持有的本服实例、共享权限会话和模块专属查询入口。 */
public record RunningModule(ModuleLifecycle instance, PermissionSession session, ModulePermissions permissions) {}
