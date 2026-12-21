package link.botwmcs.ltsxcore.api.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 嵌套配置的分类信息，子字段保存在同一文件中。 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.RECORD_COMPONENT)
public @interface ConfigCategory {
    String name() default "";
    String description() default "";
}
