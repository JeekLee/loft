package dev.jeeklee.loft.identity.infrastructure.persistence;

import dev.jeeklee.loft.identity.application.repository.NicknameAlreadyTakenException;
import dev.jeeklee.loft.identity.application.repository.UserRepository;
import dev.jeeklee.loft.identity.domain.model.NicknameTag;
import dev.jeeklee.loft.identity.domain.model.User;
import dev.jeeklee.loft.identity.domain.model.UserId;
import dev.jeeklee.loft.shared.exception.CommonErrorCode;
import dev.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.hibernate.exception.ConstraintViolationException;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

/** JPA adapter for {@link UserRepository} over {@code loft.users}. */
@Repository
class UserRepositoryImpl implements UserRepository {

    /** Unique (nickname_key, nickname_tag) constraint from V2. */
    static final String NICKNAME_UNIQUE_CONSTRAINT = "users_nickname_uk";

    /** Unique google_subject constraint from V2: two concurrent first logins of one Google account (KI-007). */
    static final String GOOGLE_SUBJECT_UNIQUE_CONSTRAINT = "users_google_subject_uk";

    private final UserJpaRepository jpa;

    UserRepositoryImpl(UserJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<User> findById(UserId id) {
        return jpa.findById(id.value()).map(UserJpaMapper::toDomain);
    }

    @Override
    public Optional<User> findByGoogleSubject(String googleSubject) {
        return jpa.findByGoogleSubject(googleSubject).map(UserJpaMapper::toDomain);
    }

    @Override
    public Set<NicknameTag> findTakenTags(String nameKey) {
        return jpa.findNicknameTagsByNicknameKey(nameKey).stream()
                .map(NicknameTag::parse)
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Inserts (never-saved user) or updates (version check) and flushes, so constraint violations surface here.
     * Use the returned user for further saves: it carries the new version.
     *
     * @throws NicknameAlreadyTakenException the (nickname key, tag) is held by another user
     * @throws dev.jeeklee.loft.shared.exception.ConflictException {@code COM-409} when {@code user} was loaded
     *     before another save of the same user (stale version), or when another user with the same Google subject
     *     was inserted first (concurrent first login)
     */
    @Override
    public User save(User user) {
        try {
            return UserJpaMapper.toDomain(jpa.saveAndFlush(UserJpaMapper.toEntity(user)));
        } catch (DataIntegrityViolationException e) {
            if (violates(e, NICKNAME_UNIQUE_CONSTRAINT)) {
                throw new NicknameAlreadyTakenException(e);
            }
            if (violates(e, GOOGLE_SUBJECT_UNIQUE_CONSTRAINT)) {
                throw ExceptionCreator.create(CommonErrorCode.CONFLICT, e);
            }
            throw e;
        } catch (OptimisticLockingFailureException e) {
            throw ExceptionCreator.create(CommonErrorCode.CONFLICT, e);
        }
    }

    @Override
    public void delete(UserId id) {
        jpa.deleteById(id.value());
    }

    private static boolean violates(DataIntegrityViolationException e, String constraint) {
        for (@Nullable Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof ConstraintViolationException violation) {
                String name = violation.getConstraintName();
                return name != null && name.toLowerCase(Locale.ROOT).endsWith(constraint);
            }
        }
        return false;
    }
}
