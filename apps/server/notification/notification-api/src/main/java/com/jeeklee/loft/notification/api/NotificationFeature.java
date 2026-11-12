package com.jeeklee.loft.notification.api;

import java.lang.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ConditionalOnProperty(prefix = "loft.features", name = "notifications", havingValue = "true")
public @interface NotificationFeature {}
