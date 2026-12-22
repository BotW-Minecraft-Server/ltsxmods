package link.botwmcs.ltsxcore.api.storage;

/** 仅影响死亡重生。正常跨维度、重连与重启均保留已保存的数据。 */
public enum PlayerDeathPolicy {
    KEEP, CLEAR
}
