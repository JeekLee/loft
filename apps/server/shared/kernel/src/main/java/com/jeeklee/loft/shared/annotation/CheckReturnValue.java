package com.jeeklee.loft.shared.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Ignoring a return value of the annotated type's methods is a compile error (Error Prone's {@code CheckReturnValue}
 * check matches the annotation by its simple name). Put it on immutable domain records: their state changes return a
 * new instance, and a call whose result is dropped would silently lose the change.
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.CONSTRUCTOR, ElementType.PACKAGE})
public @interface CheckReturnValue {}
