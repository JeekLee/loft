package com.jeeklee.loft.shared.support.security.handler;

import com.jeeklee.loft.shared.support.security.enums.Authority;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/** The common snapshot/current-state policy, also usable before identity's onboarding filter. */
@Component
@RequiredArgsConstructor
public class AuthorityChecks {

    public void require(@Nullable Authentication authentication, Authority... authorities) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || new AuthenticationTrustResolverImpl().isAnonymous(authentication)) {
            throw new InsufficientAuthenticationException("Authentication required");
        }
        if (Arrays.stream(authorities)
                .noneMatch(authority -> authentication.getAuthorities().stream()
                        .anyMatch(granted -> authority.getRole().equals(granted.getAuthority())))) {
            throw com.jeeklee.loft.shared.exception.ExceptionCreator.create(
                    com.jeeklee.loft.shared.support.security.exception.SecurityErrorCode.PERMISSION_REQUIRED);
        }
    }
}
