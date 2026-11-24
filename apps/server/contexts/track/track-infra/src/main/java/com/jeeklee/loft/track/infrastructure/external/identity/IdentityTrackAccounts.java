package com.jeeklee.loft.track.infrastructure.external.identity;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.track.application.port.TrackAccounts;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Reuses the existing missing-account error: HTTP 404 / IDN-005. */
@Component
public class IdentityTrackAccounts implements TrackAccounts {
    private final UserRepository accounts;

    public IdentityTrackAccounts(UserRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    public void requireExisting(UUID owner) {
        if (!accounts.exists(new UserId(owner.toString()))) {
            throw ExceptionCreator.create(IdentityErrorCode.USER_NOT_FOUND);
        }
    }
}
