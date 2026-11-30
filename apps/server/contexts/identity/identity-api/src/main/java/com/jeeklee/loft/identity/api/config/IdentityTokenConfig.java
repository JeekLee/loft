package com.jeeklee.loft.identity.api.config;

import com.jeeklee.loft.identity.api.auth.AuthCookieOutput;
import com.jeeklee.loft.identity.api.auth.JwtProvider;
import com.jeeklee.loft.identity.application.port.AccessTokens;
import com.jeeklee.loft.shared.support.security.properties.JwtProperties;
import com.jeeklee.loft.shared.support.security.utils.CookieUtil;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class IdentityTokenConfig {
    @Bean
    com.jeeklee.loft.identity.application.port.AuthAdmission authAdmission(
            com.jeeklee.loft.identity.api.auth.FamilyAuthAdmission admission) {
        return admission::requireFamily;
    }

    @Bean
    AccessTokens accessTokens(JwtProperties properties, Clock clock) {
        return new JwtProvider(properties, clock);
    }

    @Bean
    AuthCookieOutput authCookieOutput(CookieUtil cookies, Clock clock) {
        return new AuthCookieOutput(cookies, clock);
    }
}
