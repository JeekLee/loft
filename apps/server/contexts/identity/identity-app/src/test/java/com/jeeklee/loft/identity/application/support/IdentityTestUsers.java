package com.jeeklee.loft.identity.application.support;

import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

public final class IdentityTestUsers {

    private static final Instant T0 = Instant.parse("2026-11-04T00:00:00Z");

    private IdentityTestUsers() {}

    /** A registered, not yet onboarded user whose id and Google subject derive from {@code handle}. */
    public static User user(String handle) {
        UserId id = new UserId(
                UUID.nameUUIDFromBytes(handle.getBytes(StandardCharsets.UTF_8)).toString());
        return User.register(id, new GoogleAccount("sub-" + handle, handle + "@example.com", true), T0);
    }
}
