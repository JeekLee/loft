package com.jeeklee.loft.identity.application.service;

import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.application.event.AccountDeleted;
import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.identity.application.port.IntegrationEvents;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Account lifecycle beyond login: reading the viewer, deletion. */
@Service
@RequiredArgsConstructor
public class AccountService {

    public java.util.Optional<UserData> find(String rawId) {
        UserId id;
        try {
            id = new UserId(rawId);
        } catch (IllegalArgumentException e) {
            return java.util.Optional.empty();
        }
        return userRepository.findById(id).map(UserData::of);
    }

    public java.util.Optional<UserData> findUser(String rawId) {
        return userRepository.findById(new UserId(rawId)).map(UserData::of);
    }

    public static RuntimeException onboardingRequired() {
        return ExceptionCreator.create(IdentityErrorCode.ONBOARDING_REQUIRED);
    }

    private final UserRepository userRepository;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final IntegrationEvents integrationEvents;
    private final Clock clock;

    /**
     * The account of a logged-in caller.
     *
     * @throws com.jeeklee.loft.shared.exception.NotFoundException {@code IDN-005} for an unknown user
     */
    @Transactional(readOnly = true)
    public User get(UserId userId) {
        return userRepository
                .findById(userId)
                .orElseThrow(() -> ExceptionCreator.create(IdentityErrorCode.USER_NOT_FOUND));
    }

    /**
     * Deletes the account, writes its durable fact, then publishes the legacy {@link UserDeletedEvent}.
     * Outbox publication participates in this transaction; publication failure rolls back deletion.
     *
     * @throws com.jeeklee.loft.shared.exception.NotFoundException {@code IDN-005} for an unknown user
     */
    @Transactional
    public void delete(UserId userId) {
        if (userRepository.findById(userId).isEmpty()) {
            throw ExceptionCreator.create(IdentityErrorCode.USER_NOT_FOUND);
        }
        userRepository.delete(userId);
        integrationEvents.publish(new AccountDeleted(userId.value(), clock.millis()));
        applicationEventPublisher.publishEvent(new UserDeletedEvent(userId));
    }
}
