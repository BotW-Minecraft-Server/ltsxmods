package link.botwmcs.ltsxcore.api.storage;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

/** 成功携带独立值。写入成功仅表示内存已生效，实际写盘由原版负责。 */
public record StorageResult<T>(Status status, @Nullable T value) {
    public enum Status {
        OK, MISSING, UNAVAILABLE, BUSY, CORRUPT, NEWER_VERSION, MIGRATION_FAILED,
        DECODE_FAILED, ENCODE_FAILED, INVALID_VALUE, CALLBACK_FAILED
    }

    public StorageResult {
        Objects.requireNonNull(status);
        if ((status == Status.OK) != (value != null)) throw new IllegalArgumentException("Invalid storage result");
    }

    public boolean successful() { return status == Status.OK; }

    public static <T> StorageResult<T> success(T value) { return new StorageResult<>(Status.OK, value); }
    public static <T> StorageResult<T> failure(Status status) { return new StorageResult<>(status, null); }
}
