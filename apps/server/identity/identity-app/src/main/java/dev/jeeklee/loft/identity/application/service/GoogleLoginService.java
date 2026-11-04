package dev.jeeklee.loft.identity.application.service;

import dev.jeeklee.loft.identity.application.repository.UserRepository;
import dev.jeeklee.loft.identity.domain.model.GoogleAccount;
import dev.jeeklee.loft.identity.domain.model.User;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Google login: registers the account on first login, refreshes it afterwards, applies the admin bootstrap. */
@Service
public class GoogleLoginService {

    private final UserRepository users;
    private final UserIdGenerator ids;
    private final Clock clock;

    public GoogleLoginService(UserRepository users, UserIdGenerator ids, Clock clock) {
        this.users = users;
        this.ids = ids;
        this.clock = clock;
    }

    /**
     * Signs {@code account} in.
     *
     * @param adminBootstrapEmail {@code LOFT_ADMIN_BOOTSTRAP_EMAIL}; a verified Google email equal to it
     *     (case-insensitive, trimmed) is promoted to admin. Null or blank promotes nobody. Never demotes.
     */
    @Transactional
    public User login(GoogleAccount account, @Nullable String adminBootstrapEmail) {
        Instant now = clock.instant();
        User user = users.findByGoogleSubject(account.subject())
                .map(existing -> {
                    existing.recordLogin(account, now);
                    return existing;
                })
                .orElseGet(() -> User.register(ids.next(), account, now));
        if (isBootstrapAdmin(account, adminBootstrapEmail)) {
            user.promoteToAdmin();
        }
        return users.save(user);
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
