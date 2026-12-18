package com.platform.uop.agent.sdk.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Repeatable(ConfigEntries.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ConfigEntry {
    String key();
    ConfigType type();
    String description() default "";
    String defaultValue() default "";
    boolean required() default false;
}