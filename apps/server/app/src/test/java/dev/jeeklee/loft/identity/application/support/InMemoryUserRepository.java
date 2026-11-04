package dev.jeeklee.loft.identity.application.support;

import dev.jeeklee.loft.identity.application.repository.NicknameAlreadyTakenException;
import dev.jeeklee.loft.identity.application.repository.UserRepository;
import dev.jeeklee.loft.identity.domain.model.Nickname;
import dev.jeeklee.loft.identity.domain.model.NicknameTag;
import dev.jeeklee.loft.identity.domain.model.User;
import dev.jeeklee.loft.identity.domain.model.UserId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * In-memory {@link UserRepository} for use-case tests. Stores copies (like a database would) and enforces the
 * (nickname key, tag) uniqueness by throwing {@link NicknameAlreadyTakenException}.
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
        users.put(user.id(), copy(user));
        return copy(user);
    }

    @Override
    public void delete(UserId id) {
        users.remove(id);
    }

    /** Runs {@code hook} right before the next save, e.g. to simulate a concurrent writer. */
    public void beforeNextSave(Consumer<InMemoryUserRepository> hook) {
        this.beforeNextSave = hook;
    }

    /** Stores {@code user} directly (test setup). */
    public void put(User user) {
        users.put(user.id(), copy(user));
    }

    public int saves() {
        return saves;
    }

    public int size() {
        return users.size();
    }

    private static User copy(User u) {
        return User.restore(
                u.id(),
                u.googleSubject(),
                u.email(),
                u.role(),
                u.nickname().orElse(null),
                u.createdAt(),
                u.lastLoginAt(),
                u.version() == null ? 0L : u.version());
    }
}
