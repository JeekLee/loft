package com.jeeklee.loft.identity.api.security;

import com.jeeklee.loft.identity.application.service.AccountPresentationService;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import com.jeeklee.loft.shared.support.security.spi.AuthorityVerifier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** KI-005: sessions never override a current demotion or a deleted account. */
@Component
@RequiredArgsConstructor
public class IdentityAuthorityVerifier implements AuthorityVerifier {
    private final AccountPresentationService accountPresentationService;

    @Override
    public boolean hasAuthority(String userId, Authority authority) {
        return accountPresentationService
                .find(userId)
                .map(user -> authority == Authority.USER || "ADMIN".equals(user.role()))
                .orElse(false);
    }
}
