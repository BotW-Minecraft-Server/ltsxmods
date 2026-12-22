package link.botwmcs.ltsxcore.api.config;

import java.util.Optional;

/** 失败仅提供阶段、结构路径与原因类别，不包含配置内容或文件系统路径。 */
public record ConfigUpdate(Status status, Optional<Failure> failure) {
    public ConfigUpdate {
        if (status == null || failure == null || (status == Status.FAILED) != failure.isPresent()) {
            throw new IllegalArgumentException("Only FAILED requires failure details");
        }
    }

    public enum Status { APPLIED, UNCHANGED, FAILED }
    public record Failure(String stage, String path, String reason) {
        public Failure {
            if (stage == null || path == null || reason == null) {
                throw new IllegalArgumentException("Missing configuration failure details");
            }
        }
    }

    public static final ConfigUpdate APPLIED = new ConfigUpdate(Status.APPLIED, Optional.empty());
    public static final ConfigUpdate UNCHANGED = new ConfigUpdate(Status.UNCHANGED, Optional.empty());

    public static ConfigUpdate failed(String stage, String path, String reason) {
        return new ConfigUpdate(Status.FAILED, Optional.of(new Failure(stage, path, reason)));
    }
}
