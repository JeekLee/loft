package com.jeeklee.loft.identity.application.service;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.User;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Google login: registers the account on first login, refreshes it afterwards, applies the admin bootstrap. */
@Service
@RequiredArgsConstructor
public class GoogleLoginService {

    private final UserRepository userRepository;
    private final UserIdGenerator userIdGenerator;
    private final Clock clock;

    /**
     * Signs {@code account} in.
     *
     * @param adminBootstrapEmail {@code LOFT_ADMIN_BOOTSTRAP_EMAIL}; a verified Google email equal to it
     *     (case-insensitive, trimmed) is promoted to admin. Null or blank promotes nobody. Never demotes.
     */
    @Transactional
    public User login(GoogleAccount account, @Nullable String adminBootstrapEmail) {
        Instant now = clock.instant();
        User user = userRepository
                .findByGoogleSubject(account.subject())
                .map(existing -> existing.recordLogin(account, now))
                .orElseGet(() -> User.register(userIdGenerator.next(), account, now));
        if (isBootstrapAdmin(account, adminBootstrapEmail)) {
            user = user.promoteToAdmin();
        }
        return userRepository.save(user);
    }

    private static boolean isBootstrapAdmin(GoogleAccount account, @Nullable String bootstrapEmail) {
        if (!account.emailVerified() || bootstrapEmail == null || bootstrapEmail.isBlank()) {
            return false;
        }
        return normalize(account.email()).equals(normalize(bootstrapEmail));
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
