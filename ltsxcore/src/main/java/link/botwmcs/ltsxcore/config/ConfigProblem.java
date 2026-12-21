package link.botwmcs.ltsxcore.config;

/** 只允许传入由核心生成的结构路径和固定错误分类，不持有原始异常。 */
final class ConfigProblem extends RuntimeException {
    final String path;
    final String reason;

    ConfigProblem(String path, String reason) {
        super(reason + " at " + path);
        this.path = path;
        this.reason = reason;
    }
}
