package com.jeeklee.loft.track.application.service;

import com.jeeklee.loft.track.application.repository.LibraryRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Collection-only second phase, after TrackService has committed upload removal. */
@Service
@RequiredArgsConstructor
public class TrackAccountDeletion {
    private final LibraryRepository libraryRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void delete(UUID owner) {
        libraryRepository.lockForDeletion(owner);
        libraryRepository.deleteAccount(owner);
    }
}
