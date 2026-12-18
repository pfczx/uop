package com.platform.uop.agent.sdk.annotations;

import com.platform.uop.proto.v1.MetricType;
import com.platform.uop.proto.v1.ValueType;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface MetricDefinition {
    String name();
    MetricType type() default MetricType.METRIC_TYPE_GAUGE;
    ValueType valueType();
    String unit();
    String demandedContext();
    String[] groupByOptions() default {};
    String defaultGroupBy() default "";
}