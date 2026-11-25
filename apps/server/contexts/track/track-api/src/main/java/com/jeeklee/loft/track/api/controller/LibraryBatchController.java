package com.jeeklee.loft.track.api.controller;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.track.api.api.LibraryBatchApi;
import com.jeeklee.loft.track.api.request.LibraryRequests.EnqueueBatch;
import com.jeeklee.loft.track.api.response.LibraryResponses.BatchResult;
import com.jeeklee.loft.track.application.service.LibraryBatchEnqueue;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class LibraryBatchController implements LibraryBatchApi {
    private final LibraryBatchEnqueue batch;
    private final HttpServletRequest request;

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
