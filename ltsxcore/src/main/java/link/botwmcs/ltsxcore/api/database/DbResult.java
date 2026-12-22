package link.botwmcs.ltsxcore.api.database;

import org.jspecify.annotations.Nullable;

/** 终态不含 SQL、参数和底层异常。仅 COMMITTED 可携带业务结果，无返回值时可为空，UNKNOWN 必须先对账。 */
public record DbResult<T>(Status status, @Nullable T value, Error error) {
    public DbResult {
        if (status == null || error == null || (status == Status.COMMITTED) != (error == Error.NONE)
                || (status != Status.COMMITTED && value != null)) {
            throw new IllegalArgumentException("Invalid database result");
        }
    }

    public enum Status { COMMITTED, REJECTED, ROLLED_BACK, UNKNOWN }

    public enum Error {
        NONE, UNAVAILABLE, QUEUE_FULL, CANCELLED, LOCK_TIMEOUT, TIMEOUT, CLOSED,
        ACCESS_DENIED, INVALID_SQL, PARAMETERS, MAPPING, CONSTRAINT, TOO_MANY_ROWS,
        SCHEMA, IO, CALLBACK, CONFIRMATION_LOST
    }
}
