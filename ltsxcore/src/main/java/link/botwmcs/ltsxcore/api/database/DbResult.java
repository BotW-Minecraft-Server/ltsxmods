package link.botwmcs.ltsxcore.api.database;

/** 终态不含 SQL、参数和底层异常。仅 COMMITTED 携带业务结果，UNKNOWN 必须先对账。 */
public record DbResult<T>(Status status, T value, Error error) {
    public enum Status { COMMITTED, REJECTED, ROLLED_BACK, UNKNOWN }

    public enum Error {
        NONE, UNAVAILABLE, QUEUE_FULL, CANCELLED, LOCK_TIMEOUT, TIMEOUT, CLOSED,
        ACCESS_DENIED, INVALID_SQL, PARAMETERS, MAPPING, CONSTRAINT, TOO_MANY_ROWS,
        SCHEMA, IO, CALLBACK, CONFIRMATION_LOST
    }
}
