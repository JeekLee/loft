package com.jeeklee.loft.shared.support.security.handler;

import com.jeeklee.loft.shared.support.security.enums.Authority;
import com.jeeklee.loft.shared.support.security.spi.AuthorityVerifier;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/** The common snapshot/current-state policy, also usable before identity's onboarding filter. */
@Component
@RequiredArgsConstructor
public class AuthorityChecks {
    private final AuthorityVerifier authorityVerifier;

    public void require(@Nullable Authentication authentication, Authority... authorities) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || new AuthenticationTrustResolverImpl().isAnonymous(authentication)) {
            throw new InsufficientAuthenticationException("Authentication required");
        }
        if (Arrays.stream(authorities)
                .noneMatch(authority -> authentication.getAuthorities().stream()
                                .anyMatch(granted -> authority.getRole().equals(granted.getAuthority()))
                        && authorityVerifier.hasAuthority(authentication.getName(), authority))) {
            throw new AccessDeniedException("Required authority missing");
        }
    }
}
