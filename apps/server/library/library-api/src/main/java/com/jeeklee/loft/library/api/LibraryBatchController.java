package com.jeeklee.loft.library.api;

import com.jeeklee.loft.library.api.LibraryRequests.EnqueueBatch;
import com.jeeklee.loft.library.api.LibraryResponses.BatchResult;
import com.jeeklee.loft.library.application.service.LibraryBatchEnqueue;
import com.jeeklee.loft.shared.exception.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RestController;

@RestController
@LibraryFeature
@ConditionalOnProperty(prefix = "loft.features", name = "studio-playlist", havingValue = "true")
public class LibraryBatchController implements LibraryBatchApi {
    private final LibraryBatchEnqueue batch;
    private final HttpServletRequest request;

    public LibraryBatchController(LibraryBatchEnqueue batch, HttpServletRequest request) {
        this.batch = batch;
        this.request = request;
    }

    @Override
    public BatchResult enqueueBatch(EnqueueBatch body) {
        var principal = request.getUserPrincipal();
        if (principal == null) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        UUID owner;
        try {
            owner = UUID.fromString(principal.getName());
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        }
        return BatchResult.of(
                batch.enqueue(owner, request.isUserInRole("ADMIN"), body.studioId(), body.target(), body.itemIds()));
    }
}
