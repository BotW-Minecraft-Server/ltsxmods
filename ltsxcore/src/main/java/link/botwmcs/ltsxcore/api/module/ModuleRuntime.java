package link.botwmcs.ltsxcore.api.module;

import link.botwmcs.ltsxcore.api.accessory.ModuleAccessories;
import link.botwmcs.ltsxcore.api.chat.ModuleChat;
import link.botwmcs.ltsxcore.api.command.ActionContext;
import link.botwmcs.ltsxcore.api.config.ModuleConfig;
import link.botwmcs.ltsxcore.api.database.ModuleDatabase;
import link.botwmcs.ltsxcore.api.management.ModuleManagement;
import link.botwmcs.ltsxcore.api.management.SnapshotResult;
import link.botwmcs.ltsxcore.api.management.SnapshotScope;
import link.botwmcs.ltsxcore.api.networking.ModuleNetworking;
import link.botwmcs.ltsxcore.api.permission.ModulePermissions;
import link.botwmcs.ltsxcore.api.service.ServiceRegistry;
import link.botwmcs.ltsxcore.api.storage.ModuleStorage;

import java.util.UUID;

/** 核心为每个模块和每次开服签发的上下文，停止后不会重新生效。 */
public interface ModuleRuntime {
    /** 仅本服运行期可访问装备。 */
    ModuleAccessories accessories();

    /** 本服网络入口，onStart 绑定接收器，运行中收发。 */
    ModuleNetworking networking();

    /** 来自 Fabric 入口提供者的模组 ID。 */
    String moduleId();

    /** 同一轮开服的所有模块共享此标识。 */
    UUID serverId();

    /** 绑定本模块和本次开服的服务入口。只在 onStart 登记，在 onReady 绑定。 */
    ServiceRegistry services();

    /** 本模块的配置入口。模块只声明内容，核心管理实例和文件。 */
    ModuleConfig config();

    /** 声明和绑定本服共享库的表，运行期异步提交业务数据。 */
    ModuleDatabase database();

    /** 在 onStart 绑定本服的游戏对象存档，不需要申请数据库表。 */
    ModuleStorage storage();

    /** 本服、本模块的健康与指标上报入口。无需登记共享服务。 */
    ModuleManagement management();

    /** 本模块的定向聊天入口。onStart 声明卡片，运行期投递。 */
    ModuleChat chat();

    /** 独立的只读查询。只接受当前服务器线程的有效操作，每次重新核验核心检查权限。 */
    SnapshotResult snapshot(ActionContext actor, SnapshotScope scope);

    /** 仅在本服运行期间查询已声明的节点，不能登记或授予权限。 */
    ModulePermissions permissions();

    /** 仅在所有模块完成 onReady 后到开始停服前为真。不能代替服务器线程检查。 */
    boolean isRunning();
}
