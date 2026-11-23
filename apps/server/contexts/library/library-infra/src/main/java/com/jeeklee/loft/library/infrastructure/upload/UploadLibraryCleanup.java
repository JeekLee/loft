package com.jeeklee.loft.library.infrastructure.upload;

import com.jeeklee.loft.library.application.service.LibraryService;
import com.jeeklee.loft.upload.application.event.UploadDeleted;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class UploadLibraryCleanup {
    private final LibraryService library;

    UploadLibraryCleanup(LibraryService library) {
        this.library = library;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(UploadDeleted event) {
        library.uploadDeleted(
                UUID.fromString(event.ownerId().value()),
                UUID.fromString(event.uploadId().value()));
    }
}
