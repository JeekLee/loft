package com.jeeklee.loft.support;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.time.Instant;
import java.util.UUID;

/**
 * Accounts that exist in {@code loft.users} for ITs that drive the studio use cases directly: approving refuses an
 * applicant whose account does not exist ({@code STU-040}, TD-015).
 */
public final class TestAccounts {

    private static final Instant REGISTERED_AT = Instant.parse("2026-11-16T00:00:00Z");

    private TestAccounts() {}

    /** Registers a new account and returns its id. */
    public static String register(UserRepository users) {
        return ensure(users, UUID.randomUUID().toString());
    }

    /** Registers an account with {@code id} unless one exists; returns {@code id}. */
    public static String ensure(UserRepository users, String id) {
        UserId userId = new UserId(id);
        if (users.findById(userId).isEmpty()) {
            String subject = "it-" + id;
            users.save(
                    User.register(userId, new GoogleAccount(subject, subject + "@example.com", true), REGISTERED_AT));
        }
        return id;
    }
}
