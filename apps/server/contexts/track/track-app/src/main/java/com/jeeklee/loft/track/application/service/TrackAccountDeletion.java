package com.jeeklee.loft.track.application.service;

import com.jeeklee.loft.track.application.repository.LibraryRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Collection-only second phase, after TrackService has committed upload removal. */
@Service
public class TrackAccountDeletion {
    private final LibraryRepository repository;

    public TrackAccountDeletion(LibraryRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void delete(UUID owner) {
        repository.lockForDeletion(owner);
        repository.deleteAccount(owner);
    }
}
