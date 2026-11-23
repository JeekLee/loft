package com.jeeklee.loft.identity.application.support;

import com.jeeklee.loft.identity.application.repository.NicknameAlreadyTakenException;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.Nickname;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * In-memory {@link UserRepository} for use-case tests. Stores copies (like a database would) and enforces the
 * (nickname key, tag) uniqueness by throwing {@link NicknameAlreadyTakenException}. Honours the version contract
 * like the JPA adapter: a save assigns version 0 to a new user and increments it afterwards, and saving a copy whose
 * version differs from the stored one (stale, or never saved over a stored user) is {@code COM-409}.
 */
public final class InMemoryUserRepository implements UserRepository {

    private final Map<UserId, User> users = new LinkedHashMap<>();
    private Consumer<InMemoryUserRepository> beforeNextSave = repo -> {};
    private int saves;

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
    public User save(User user) {
        saves++;
        Consumer<InMemoryUserRepository> hook = beforeNextSave;
        beforeNextSave = repo -> {};
        hook.accept(this);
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
        @Nullable User stored = users.get(user.id());
        long version;
        if (stored == null) {
            version = 0L;
        } else if (Objects.equals(stored.version(), user.version())) {
            version = Objects.requireNonNull(stored.version()) + 1;
        } else {
            throw ExceptionCreator.create(CommonErrorCode.CONFLICT);
        }
        users.put(user.id(), copy(user, version));
        return copy(user, version);
    }

    @Override
    public void delete(UserId id) {
        users.remove(id);
    }

    /** Runs {@code hook} right before the next save, e.g. to simulate a concurrent writer. */
    public void beforeNextSave(Consumer<InMemoryUserRepository> hook) {
        this.beforeNextSave = hook;
    }

    /** Stores {@code user} directly (test setup), bypassing the version check; a never-saved user gets 0. */
    public void put(User user) {
        users.put(user.id(), copy(user, user.version() == null ? 0L : user.version()));
    }

    public int saves() {
        return saves;
    }

    public int size() {
        return users.size();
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
