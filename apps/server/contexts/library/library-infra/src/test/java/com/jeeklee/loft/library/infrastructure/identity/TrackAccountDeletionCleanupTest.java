package com.jeeklee.loft.library.infrastructure.identity;

import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.library.application.service.LibraryAccountDeletion;
import com.jeeklee.loft.library.application.service.TrackService;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TrackAccountDeletionCleanupTest {
    private final TrackService uploads = mock(TrackService.class);
    private final LibraryAccountDeletion library = mock(LibraryAccountDeletion.class);
    private final TrackAccountDeletionCleanup cleanup = new TrackAccountDeletionCleanup(uploads, library);
    private final UUID owner = UUID.randomUUID();
    private final UserDeletedEvent event = new UserDeletedEvent(new UserId(owner.toString()));

    @Test
    void commitsUploadCleanupBeforeCollectionCleanup() {
        cleanup.onUserDeleted(event);
        var order = inOrder(uploads, library);
        order.verify(uploads).deleteAllOf(MemberId.of(owner));
        order.verify(library).delete(owner);
    }

    @Test
    void uploadFailureSkipsCollectionCleanup() {
        when(uploads.deleteAllOf(MemberId.of(owner))).thenThrow(new IllegalStateException("upload failed"));
        cleanup.onUserDeleted(event);
        verifyNoInteractions(library);
    }

    @Test
    void replayRetriesBothPhasesAfterCollectionFailure() {
        doThrow(new IllegalStateException("collection failed"))
                .doNothing()
                .when(library)
                .delete(owner);
        cleanup.onUserDeleted(event);
        cleanup.onUserDeleted(event);
        verify(uploads, times(2)).deleteAllOf(MemberId.of(owner));
        verify(library, times(2)).delete(owner);
    }
}
