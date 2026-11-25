package com.jeeklee.loft.track.infrastructure.external.identity;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.track.application.port.TrackAccounts;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Reuses the existing missing-account error: HTTP 404 / IDN-005. */
@Component
@RequiredArgsConstructor
public class IdentityTrackAccounts implements TrackAccounts {
    private final UserRepository userRepository;

    @Override
    public void requireExisting(UUID owner) {
        if (!userRepository.exists(new UserId(owner.toString()))) {
            throw ExceptionCreator.create(IdentityErrorCode.USER_NOT_FOUND);
        }
    }
}
