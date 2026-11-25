package com.jeeklee.loft.identity.api.security;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import com.jeeklee.loft.shared.support.security.spi.AuthorityVerifier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** KI-005: sessions never override a current demotion or a deleted account. */
@Component
@RequiredArgsConstructor
public class IdentityAuthorityVerifier implements AuthorityVerifier {
    private final UserRepository userRepository;

    @Override
    public boolean hasAuthority(String userId, Authority authority) {
        UserId id;
        try {
            id = new UserId(userId);
        } catch (IllegalArgumentException e) {
            return false;
        }
        return userRepository
                .findById(id)
                .map(user -> authority == Authority.USER || user.role() == Role.ADMIN)
                .orElse(false);
    }
}
