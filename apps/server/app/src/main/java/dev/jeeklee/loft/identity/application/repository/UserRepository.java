package dev.jeeklee.loft.identity.application.repository;

import dev.jeeklee.loft.identity.domain.model.NicknameTag;
import dev.jeeklee.loft.identity.domain.model.User;
import dev.jeeklee.loft.identity.domain.model.UserId;
import java.util.Optional;
import java.util.Set;

/** Port for the {@link User} aggregate. */
public interface UserRepository {

    Optional<User> findById(UserId id);

    Optional<User> findByGoogleSubject(String googleSubject);

    /** Tags in use with the nickname name key {@code nameKey} (see {@code NicknameName.key()}), by any user. */
    Set<NicknameTag> findTakenTags(String nameKey);

    /**
     * Inserts or updates {@code user}. The write must reach the database before returning (flush), so a unique
     * violation surfaces here and not at commit.
     *
     * @throws NicknameAlreadyTakenException another user already holds the same (name key, tag)
     */
    User save(User user);

    /** Deletes the user; no-op if absent. */
    void delete(UserId id);
}
