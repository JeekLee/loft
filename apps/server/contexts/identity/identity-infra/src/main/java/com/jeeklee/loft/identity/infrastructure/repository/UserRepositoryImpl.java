package com.jeeklee.loft.identity.infrastructure.repository;

import com.jeeklee.loft.identity.application.exception.NicknameAlreadyTakenException;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.identity.infrastructure.mapper.UserEntityMapper;
import com.jeeklee.loft.identity.infrastructure.repository.jpa.JpaUserRepository;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

/** JPA adapter for {@link UserRepository} over {@code loft.users}. */
@Repository
@RequiredArgsConstructor
class UserRepositoryImpl implements UserRepository {

    /** Unique (nickname_key, nickname_tag) constraint from V2. */
    static final String NICKNAME_UNIQUE_CONSTRAINT = "users_nickname_uk";

    /** Unique google_subject constraint from V2: two concurrent first logins of one Google account (KI-007). */
    static final String GOOGLE_SUBJECT_UNIQUE_CONSTRAINT = "users_google_subject_uk";

    private final JpaUserRepository jpaUserRepository;

    @Override
    public Optional<User> findExactNickname(String name, String tag) {
        return jpaUserRepository.findByNicknameNameAndNicknameTag(name, tag).map(UserEntityMapper::toDomain);
    }

    @Override
    public boolean exists(UserId id) {
        return jpaUserRepository.existsById(id.value());
    }

    @Override
    public Optional<User> findById(UserId id) {
        return jpaUserRepository.findById(id.value()).map(UserEntityMapper::toDomain);
    }

    /** One query for many users (moderation's block and report lists). */
    @Override
    public List<User> findAllById(Collection<UserId> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jpaUserRepository
                .findAllById(ids.stream().map(UserId::value).distinct().toList())
                .stream()
                .map(UserEntityMapper::toDomain)
                .toList();
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return jpaUserRepository
                .findFirstByEmailIgnoreCaseOrderByCreatedAtAsc(email)
                .map(UserEntityMapper::toDomain);
    }

    @Override
    public Optional<User> findByGoogleSubject(String googleSubject) {
        return jpaUserRepository.findByGoogleSubject(googleSubject).map(UserEntityMapper::toDomain);
    }

    @Override
    public Set<NicknameTag> findTakenTags(String nameKey) {
        return jpaUserRepository.findNicknameTagsByNicknameKey(nameKey).stream()
                .map(NicknameTag::parse)
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Inserts (never-saved user) or updates (version check) and flushes, so constraint violations surface here.
     * Use the returned user for further saves: it carries the new version.
     *
     * @throws NicknameAlreadyTakenException the (nickname key, tag) is held by another user
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code COM-409} when {@code user} was loaded
     *     before another save of the same user (stale version), or when another user with the same Google subject
     *     was inserted first (concurrent first login)
     */
    @Override
    public User save(User user) {
        try {
            return UserEntityMapper.toDomain(jpaUserRepository.saveAndFlush(UserEntityMapper.toEntity(user)));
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
        jpaUserRepository.deleteById(id.value());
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
