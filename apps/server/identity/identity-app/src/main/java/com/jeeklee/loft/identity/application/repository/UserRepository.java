package com.jeeklee.loft.identity.application.repository;

import com.jeeklee.loft.identity.domain.model.NicknameTag;
import com.jeeklee.loft.identity.domain.model.User;
import com.jeeklee.loft.identity.domain.model.UserId;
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
     * violation surfaces here and not at commit. Updates are optimistic-locked on {@link User#version()}: keep
     * using the returned user, which carries the new version.
     *
     * @throws NicknameAlreadyTakenException another user already holds the same (name key, tag)
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code COM-409} when {@code user} is a stale copy
     *     (the same user was saved after it was loaded)
     */
    User save(User user);

    /** Deletes the user; no-op if absent. */
    void delete(UserId id);
}
