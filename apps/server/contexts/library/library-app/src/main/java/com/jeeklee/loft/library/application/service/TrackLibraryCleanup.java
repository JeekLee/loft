package com.jeeklee.loft.library.application.service;

import com.jeeklee.loft.library.application.event.TrackDeleted;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class TrackLibraryCleanup {
    private final LibraryService library;

    TrackLibraryCleanup(LibraryService library) {
        this.library = library;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(TrackDeleted event) {
        library.uploadDeleted(
                UUID.fromString(event.ownerId().value()),
                UUID.fromString(event.uploadId().value()));
    }
}
