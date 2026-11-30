package com.jeeklee.loft.identity.infrastructure.dao;

import com.jeeklee.loft.identity.application.dto.AuthAccount;
import com.jeeklee.loft.identity.application.port.AuthAccounts;
import com.jeeklee.loft.identity.infrastructure.repository.jpa.JpaUserRepository;
import java.util.Optional;

/** Explicitly wired in J2; current-role/authVersion query stays inside identity. */
public final class JpaAuthAccounts implements AuthAccounts {
    private final JpaUserRepository jpaUserRepository;

    public JpaAuthAccounts(JpaUserRepository jpaUserRepository) {
        this.jpaUserRepository = jpaUserRepository;
    }

    @Override
    public Optional<AuthAccount> find(String userId) {
        try {
            return jpaUserRepository
                    .findById(userId)
                    .map(row -> new AuthAccount(
                            row.id(),
                            row.role().name(),
                            row.authVersion(),
                            row.nicknameName() != null && row.avatarSkin() != null));
        } catch (org.springframework.dao.DataAccessException ignored) {
            throw com.jeeklee.loft.shared.exception.ExceptionCreator.create(
                    com.jeeklee.loft.identity.application.enums.AuthErrorCode.AUTH_UNAVAILABLE);
        }
    }
}
