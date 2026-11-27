package com.jeeklee.loft.identity.api.security;

import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.application.exception.OnboardingRequiredException;
import com.jeeklee.loft.identity.application.service.AccountPresentationService;
import com.jeeklee.loft.shared.support.security.exception.AccountUnavailableException;
import com.jeeklee.loft.shared.support.security.spi.AccountSecurityPolicy;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.security.web.servlet.util.matcher.MvcRequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.handler.HandlerMappingIntrospector;

/** Identity owns account lifecycle policy, including onboarding exemptions. */
@Component
@RequiredArgsConstructor
public class IdentityAccountSecurityPolicy implements AccountSecurityPolicy {
    private static final Set<String> ALLOWED =
            Set.of("GET /api/me", "PUT /api/me/nickname", "PUT /api/me/avatar", "DELETE /api/me", "POST /api/logout");
    private final AccountPresentationService accountPresentationService;
    private final HandlerMappingIntrospector handlerMappingIntrospector;

    @Override
    public void checkRequest(String principalName, HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String route = request.getMethod() + " " + path;
        if (route.equals("POST /api/dev/login")) return;
        var user = accountPresentationService.find(principalName);
        if (user.isEmpty() && new MvcRequestMatcher(handlerMappingIntrospector, "/api/admin/**").matches(request))
            return;
        UserData account = user.orElseThrow(AccountUnavailableException::new);
        if (!account.onboarded() && !ALLOWED.contains(route)) throw new OnboardingRequiredException();
    }

    @Override
    public String requireRealtimeAccount(String principalName) {
        // HTTP's account guard owns stale-session invalidation. Preserve the standalone handshake's
        // rejection-only behavior if the account disappears between that guard and this second read.
        UserData account = accountPresentationService
                .find(principalName)
                .orElseThrow(() -> new com.jeeklee.loft.shared.exception.UnauthorizedException(
                        com.jeeklee.loft.shared.exception.CommonErrorCode.UNAUTHENTICATED));
        if (!account.onboarded()) throw new OnboardingRequiredException();
        return account.id();
    }

    @Override
    public boolean isRealtimeAccountValid(String userId) {
        return accountPresentationService.find(userId).map(UserData::onboarded).orElse(false);
    }
}
