package com.jeeklee.loft.identity.application.service;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Account lifecycle beyond login: reading the viewer, deletion. */
@Service
public class AccountService {

    private final UserRepository users;
    private final ApplicationEventPublisher events;

    public AccountService(UserRepository users, ApplicationEventPublisher events) {
        this.users = users;
        this.events = events;
    }

    /**
     * The account of a logged-in caller.
     *
     * @throws com.jeeklee.loft.shared.exception.NotFoundException {@code IDN-005} for an unknown user
     */
    @Transactional(readOnly = true)
    public User get(UserId userId) {
        return users.findById(userId).orElseThrow(() -> ExceptionCreator.create(IdentityErrorCode.USER_NOT_FOUND));
    }

    /**
     * Deletes the account, then publishes {@link UserDeletedEvent}.
     *
     * @throws com.jeeklee.loft.shared.exception.NotFoundException {@code IDN-005} for an unknown user
     */
    @Transactional
    public void delete(UserId userId) {
        if (users.findById(userId).isEmpty()) {
            throw ExceptionCreator.create(IdentityErrorCode.USER_NOT_FOUND);
        }
        users.delete(userId);
        events.publishEvent(new UserDeletedEvent(userId));
    }
}
