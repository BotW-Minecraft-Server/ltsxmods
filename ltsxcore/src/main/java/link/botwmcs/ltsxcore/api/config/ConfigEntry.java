package link.botwmcs.ltsxcore.api.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 字段显示信息。配置键始终使用记录组件名。 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.RECORD_COMPONENT)
public @interface ConfigEntry {
    String name() default "";
    String description() default "";
    String unit() default "";
}
