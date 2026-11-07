package com.jeeklee.loft.library.api;

import java.lang.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ConditionalOnProperty(prefix = "loft.features", name = "bag-library", havingValue = "true")
public @interface LibraryFeature {}
