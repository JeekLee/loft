package com.jeeklee.loft.shared.support.security.config;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;

@Configuration(proxyBeanMethods = false)
@org.springframework.context.annotation.EnableAspectJAutoProxy(proxyTargetClass = true)
@org.springframework.context.annotation.Import({
    com.jeeklee.loft.shared.support.security.annotation.RequireAuthorityAspect.class,
    com.jeeklee.loft.shared.support.security.handler.AuthorityChecks.class
})
public class SecuritySupportConfig {
    static {
        SpringDocUtils.getConfig().addAnnotationsToIgnore(CurrentUserId.class);
    }

    @Bean
    CsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository tokens = CookieCsrfTokenRepository.withHttpOnlyFalse();
        tokens.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
        return tokens;
    }
}
