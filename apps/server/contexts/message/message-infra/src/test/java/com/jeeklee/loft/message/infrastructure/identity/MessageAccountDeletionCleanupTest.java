package com.jeeklee.loft.message.infrastructure.identity;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.message.application.service.MessageAccountDeletion;
import com.jeeklee.loft.message.domain.model.common.UserId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;

class MessageAccountDeletionCleanupTest {
    final MessageAccountDeletion deletion = mock(MessageAccountDeletion.class);
    final MessageAccountDeletionCleanup cleanup = new MessageAccountDeletionCleanup(deletion);
    final UUID id = UUID.randomUUID();
    final UserDeletedEvent event =
            new UserDeletedEvent(new com.jeeklee.loft.identity.domain.model.user.UserId(id.toString()));

    @Test
    void retriesALostLockRaceUntilItCommits() {
        doThrow(new CannotAcquireLockException("deadlock detected"))
                .doThrow(new CannotAcquireLockException("deadlock detected"))
                .doNothing()
                .when(deletion)
                .delete(new UserId(id));
        cleanup.deleted(event);
        verify(deletion, times(3)).delete(new UserId(id));
    }

    @Test
    void givesUpAfterABoundedNumberOfAttemptsWithoutBreakingTheCaller() {
        doThrow(new CannotAcquireLockException("deadlock detected"))
                .when(deletion)
                .delete(new UserId(id));
        assertThatCode(() -> cleanup.deleted(event)).doesNotThrowAnyException();
        verify(deletion, times(MessageAccountDeletionCleanup.ATTEMPTS)).delete(new UserId(id));
    }

    @Test
    void otherFailuresAreNotRetried() {
        doThrow(new DataIntegrityViolationException("x")).when(deletion).delete(new UserId(id));
        assertThatCode(() -> cleanup.deleted(event)).doesNotThrowAnyException();
        verify(deletion, times(1)).delete(new UserId(id));
    }
}
