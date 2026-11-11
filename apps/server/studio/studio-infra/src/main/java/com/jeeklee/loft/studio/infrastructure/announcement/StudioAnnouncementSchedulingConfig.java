package com.jeeklee.loft.studio.infrastructure.announcement;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** The first annotation-based daily cleanup; Spring owns and stops its scheduler. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class StudioAnnouncementSchedulingConfig {}
