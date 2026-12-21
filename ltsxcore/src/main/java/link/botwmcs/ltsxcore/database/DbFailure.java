package link.botwmcs.ltsxcore.database;

import link.botwmcs.ltsxcore.api.database.DbResult.Error;

/** 对外只传递稳定的错误类别，避免把 SQL 或业务数据带入日志。 */
final class DbFailure extends RuntimeException {
    final Error error;

    DbFailure(Error error) {
        super(error.name());
        this.error = error;
    }

    static void check(boolean condition, Error error) {
        if (!condition) throw new DbFailure(error);
    }
}
