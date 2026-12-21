package link.botwmcs.ltsxcore.api.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 数值或区间端点的闭区间约束，越界时拒绝整个候选值。 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.RECORD_COMPONENT)
public @interface ConfigRange {
    double min();
    double max();
}
