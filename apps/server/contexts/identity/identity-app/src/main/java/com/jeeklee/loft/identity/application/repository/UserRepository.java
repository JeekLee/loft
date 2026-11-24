package com.jeeklee.loft.identity.application.repository;

import com.jeeklee.loft.identity.application.exception.NicknameAlreadyTakenException;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port for the {@link User} aggregate. */
public interface UserRepository {
    default Optional<User> findExactNickname(String name, String tag) {
        return Optional.empty();
    }

    Optional<User> findById(UserId id);

    /** Owner-scoped liveness check; persistence adapters may avoid loading the aggregate. */
    default boolean exists(UserId id) {
        return findById(id).isPresent();
    }

    /** The users that exist among {@code ids}, in no particular order (deleted or unknown ids are skipped). */
    default List<User> findAllById(Collection<UserId> ids) {
        return ids.stream()
                .distinct()
                .map(this::findById)
                .flatMap(Optional::stream)
                .toList();
    }

    /** Case-insensitive email lookup for the configured bootstrap administrator. */
    default Optional<User> findByEmail(String email) {
        return Optional.empty();
    }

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
