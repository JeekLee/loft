package com.jeeklee.loft.identity.application.service;

import com.jeeklee.loft.identity.application.event.NicknameChangedEvent;
import com.jeeklee.loft.identity.application.port.RandomPort;
import com.jeeklee.loft.identity.application.repository.NicknameAlreadyTakenException;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.Nickname;
import com.jeeklee.loft.identity.domain.model.user.NicknameName;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.identity.domain.service.NicknameTagAllocator;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/**
 * Sets a user's nickname (first time and later changes). Keeps the current tag when the new name with that tag is
 * free, else allocates one. A concurrent (key, tag) clash at save is retried once with fresh taken tags.
 *
 * <p>Deliberately not {@code @Transactional}: each attempt's save must run in its own transaction, because a
 * unique violation aborts the surrounding PostgreSQL transaction and a retry inside it would fail.
 */
@Service
public class NicknameService {

    static final int ATTEMPTS = 2;

    private final UserRepository users;
    private final RandomPort random;
    private final ApplicationEventPublisher events;
    private final NicknameTagAllocator allocator = new NicknameTagAllocator();

    public NicknameService(UserRepository users, RandomPort random, ApplicationEventPublisher events) {
        this.users = users;
        this.random = random;
        this.events = events;
    }

    /**
     * Normalizes and validates {@code rawName}, assigns a tag and saves. When the nickname others see changed,
     * publishes {@link NicknameChangedEvent} once, after the save committed (M1 review m6).
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code IDN-001}/{@code IDN-002} for a bad
     *     name, {@code IDN-003} when all tags are taken, {@code IDN-005} for an unknown user, {@code COM-409}
     *     when the retry clashes again
     */
    public User set(UserId userId, String rawName) {
        NicknameName name = NicknameName.of(rawName);
        for (int attempt = 1; ; attempt++) {
            User user =
                    users.findById(userId).orElseThrow(() -> ExceptionCreator.create(IdentityErrorCode.USER_NOT_FOUND));
            Optional<Nickname> before = user.nickname();
            Nickname after = new Nickname(name, chooseTag(user, name));
            try {
                User saved = users.save(user.changeNickname(after));
                if (!before.equals(Optional.of(after))) {
                    // The save above committed its own transaction (no surrounding one), so this is after commit.
                    events.publishEvent(new NicknameChangedEvent(
                            userId, after.name().value(), after.tag().value()));
                }
                return saved;
            } catch (NicknameAlreadyTakenException e) {
                if (attempt >= ATTEMPTS) {
                    throw ExceptionCreator.create(CommonErrorCode.CONFLICT, e);
                }
            }
        }
    }

    private NicknameTag chooseTag(User user, NicknameName name) {
        Set<NicknameTag> taken = new HashSet<>(users.findTakenTags(name.key()));
        Optional<Nickname> current = user.nickname();
        // The user's own row is among the taken tags when the key does not change; it is not a clash.
        current.filter(n -> n.name().key().equals(name.key())).ifPresent(n -> taken.remove(n.tag()));
        return current.map(Nickname::tag)
                .filter(tag -> !taken.contains(tag))
                .orElseGet(() -> allocator.allocate(taken, random::nextInt));
    }
}
