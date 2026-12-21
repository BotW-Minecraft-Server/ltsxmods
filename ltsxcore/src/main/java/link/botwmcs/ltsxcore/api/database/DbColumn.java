package link.botwmcs.ltsxcore.api.database;

import java.lang.annotation.*;

/** defaultValue 是常量文本，按列类型解析后引用，不能提供 SQL 表达式。 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.RECORD_COMPONENT)
public @interface DbColumn {
    String name() default "";
    boolean primaryKey() default false;
    boolean unique() default false;
    boolean nullable() default false;
    double min() default Double.NEGATIVE_INFINITY;
    double max() default Double.POSITIVE_INFINITY;
    String defaultValue() default "\u0000";
}
