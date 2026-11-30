package com.jeeklee.loft.api.config;

import com.jeeklee.loft.shared.support.security.jwt.JwtResolver;
import com.jeeklee.loft.shared.support.security.properties.JwtProperties;
import com.jeeklee.loft.shared.support.security.utils.CookieUtil;
import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

@Configuration(proxyBeanMethods = false)
public class JwtConfig {
    @Bean
    JwtProperties jwtProperties(Environment env) {
        return new JwtProperties(
                env.getRequiredProperty("LOFT_JWT_ACTIVE_KID"),
                env.getRequiredProperty("LOFT_JWT_ACTIVE_SECRET_B64"),
                optional(env, "LOFT_JWT_PREVIOUS_KID"),
                optional(env, "LOFT_JWT_PREVIOUS_SECRET_B64"),
                Duration.ofSeconds(30));
    }

    @Bean
    JwtResolver jwtResolver(JwtProperties properties, Clock clock) {
        return new JwtResolver(properties, clock);
    }

    @Bean
    CookieUtil cookieUtil(Environment env) {
        return new CookieUtil(!env.acceptsProfiles(Profiles.of("dev", "e2e")));
    }

    private static @org.jspecify.annotations.Nullable String optional(Environment env, String key) {
        String value = env.getProperty(key);
        return value == null || value.isBlank() ? null : value;
    }
}
