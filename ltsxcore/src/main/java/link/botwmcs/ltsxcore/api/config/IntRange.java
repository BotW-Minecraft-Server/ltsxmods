package link.botwmcs.ltsxcore.api.config;

/** 两端均可配置的整数闭区间。 */
public record IntRange(int min, int max) {
    public IntRange {
        if (min > max) throw new IllegalArgumentException("Reversed integer range");
    }
}
