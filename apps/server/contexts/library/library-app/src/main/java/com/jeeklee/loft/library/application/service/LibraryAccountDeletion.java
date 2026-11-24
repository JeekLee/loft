package com.jeeklee.loft.library.application.service;

import com.jeeklee.loft.library.application.repository.LibraryRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Collection-only second phase, after TrackService has committed upload removal. */
@Service
public class LibraryAccountDeletion {
    private final LibraryRepository repository;

    public LibraryAccountDeletion(LibraryRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void delete(UUID owner) {
        repository.lockForDeletion(owner);
        repository.deleteAccount(owner);
    }
}
