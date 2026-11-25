package com.jeeklee.loft.shared.support.security.annotation;

import com.jeeklee.loft.shared.support.security.enums.Authority;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Requires at least one listed authority in both the login snapshot and the current account. */
@Inherited
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireAuthority {
    Authority[] value();
}
