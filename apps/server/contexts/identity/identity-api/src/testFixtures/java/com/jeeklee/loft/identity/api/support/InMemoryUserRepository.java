package com.jeeklee.loft.identity.api.support;

import com.jeeklee.loft.identity.application.repository.NicknameAlreadyTakenException;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.Nickname;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * In-memory {@link UserRepository} for the security unit and slice tests (no database). Stores copies, like a
 * database would, assigns versions like the JPA adapter (no stale-version check here) and enforces the
 * (nickname key, tag) uniqueness.
 */
public final class InMemoryUserRepository implements UserRepository {

    private final Map<UserId, User> users = new ConcurrentHashMap<>();

    @Override
    public Optional<User> findById(UserId id) {
        return Optional.ofNullable(users.get(id)).map(InMemoryUserRepository::copy);
    }

    @Override
    public Optional<User> findByGoogleSubject(String googleSubject) {
        return users.values().stream()
                .filter(u -> u.googleSubject().equals(googleSubject))
                .findFirst()
                .map(InMemoryUserRepository::copy);
    }

    @Override
    public Set<NicknameTag> findTakenTags(String nameKey) {
        return users.values().stream()
                .flatMap(u -> u.nickname().stream())
                .filter(n -> n.name().key().equals(nameKey))
                .map(Nickname::tag)
                .collect(Collectors.toSet());
    }

    @Override
    public synchronized User save(User user) {
        user.nickname().ifPresent(n -> {
            boolean clash = users.values().stream()
                    .filter(other -> !other.id().equals(user.id()))
                    .flatMap(other -> other.nickname().stream())
                    .anyMatch(o ->
                            o.name().key().equals(n.name().key()) && o.tag().equals(n.tag()));
            if (clash) {
                throw new NicknameAlreadyTakenException();
            }
        });
        User stored = users.get(user.id());
        long version = stored == null ? 0L : Objects.requireNonNull(stored.version()) + 1;
        users.put(user.id(), copy(user, version));
        return copy(user, version);
    }

    @Override
    public void delete(UserId id) {
        users.remove(id);
    }

    public void clear() {
        users.clear();
    }

    private static User copy(User u) {
        return copy(u, Objects.requireNonNull(u.version(), "stored users have a version"));
    }

    private static User copy(User u, long version) {
        return User.restore(
                u.id(),
                u.googleSubject(),
                u.email(),
                u.role(),
                u.nickname().orElse(null),
                u.avatar().orElse(null),
                u.createdAt(),
                u.lastLoginAt(),
                version);
    }
}
