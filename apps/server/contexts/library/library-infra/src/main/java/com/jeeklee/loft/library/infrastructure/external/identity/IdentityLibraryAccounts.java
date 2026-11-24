package com.jeeklee.loft.library.infrastructure.external.identity;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.library.application.port.LibraryAccounts;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Reuses the existing missing-account error: HTTP 404 / IDN-005. */
@Component
public class IdentityLibraryAccounts implements LibraryAccounts {
    private final UserRepository accounts;

    public IdentityLibraryAccounts(UserRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    public void requireExisting(UUID owner) {
        if (!accounts.exists(new UserId(owner.toString()))) {
            throw ExceptionCreator.create(IdentityErrorCode.USER_NOT_FOUND);
        }
    }
}
