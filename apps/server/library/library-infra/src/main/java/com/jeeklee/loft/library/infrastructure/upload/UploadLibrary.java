package com.jeeklee.loft.library.infrastructure.upload;

import com.jeeklee.loft.library.application.port.LibraryUploads;
import com.jeeklee.loft.upload.application.service.UploadQueries;
import com.jeeklee.loft.upload.domain.model.MemberId;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
class UploadLibrary implements LibraryUploads {
    private final UploadQueries queries;

    UploadLibrary(UploadQueries queries) {
        this.queries = queries;
    }

    @Override
    public List<Upload> mine(UUID owner) {
        return queries.mine(new MemberId(owner.toString())).items().stream()
                .map(u -> new Upload(
                        UUID.fromString(u.uploadId().value()),
                        u.title(),
                        Math.toIntExact(u.durationMs()),
                        u.lyricsKind().name(),
                        u.hasCover(),
                        u.createdAt()))
                .toList();
    }
}
