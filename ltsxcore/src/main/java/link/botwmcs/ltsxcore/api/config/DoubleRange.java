package link.botwmcs.ltsxcore.api.config;

/** 两端均可配置的有限浮点闭区间。 */
public record DoubleRange(double min, double max) {
    public DoubleRange {
        if (!Double.isFinite(min) || !Double.isFinite(max) || min > max) {
            throw new IllegalArgumentException("Invalid floating-point range");
        }
    }
}
