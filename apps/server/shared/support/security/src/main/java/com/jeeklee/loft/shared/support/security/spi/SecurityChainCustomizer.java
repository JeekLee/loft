package com.jeeklee.loft.shared.support.security.spi;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;

/** Contributes BC-owned login providers and logout effects to the shared chain. */
@FunctionalInterface
public interface SecurityChainCustomizer {
    void customize(HttpSecurity http) throws Exception;
}
