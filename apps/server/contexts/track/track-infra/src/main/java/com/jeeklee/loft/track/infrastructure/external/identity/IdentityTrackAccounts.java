package com.jeeklee.loft.track.infrastructure.external.identity;

import com.jeeklee.loft.identity.api.internal.MemberDirectory;
import com.jeeklee.loft.track.application.port.TrackAccounts;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Reuses the existing missing-account error: HTTP 404 / IDN-005. */
@Component
@RequiredArgsConstructor
public class IdentityTrackAccounts implements TrackAccounts {
    private final MemberDirectory memberDirectory;

    @Override
    public void requireExisting(UUID owner) {
        memberDirectory.requireExisting(owner.toString());
    }
}
