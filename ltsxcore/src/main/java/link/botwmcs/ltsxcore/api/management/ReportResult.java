package link.botwmcs.ltsxcore.api.management;

/** 单项上报结果。失败不应触发业务重试。 */
public enum ReportResult {
    APPLIED,
    INACTIVE,
    WRONG_THREAD,
    WRONG_PHASE,
    WRONG_MODULE,
    INVALID_HEALTH,
    FOREIGN_HANDLE,
    NEGATIVE_DELTA,
    OVERFLOW,
    NON_FINITE,
    CLOCK_FAILURE
}
