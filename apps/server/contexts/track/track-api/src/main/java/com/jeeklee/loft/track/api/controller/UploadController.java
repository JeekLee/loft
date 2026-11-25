package com.jeeklee.loft.track.api.controller;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.track.api.api.UploadApi;
import com.jeeklee.loft.track.api.request.UploadPatchRequest;
import com.jeeklee.loft.track.api.response.MyUploadsResponse;
import com.jeeklee.loft.track.api.response.UploadResponse;
import com.jeeklee.loft.track.application.dto.CoverInput;
import com.jeeklee.loft.track.application.dto.MyTracks;
import com.jeeklee.loft.track.application.dto.TrackMeta;
import com.jeeklee.loft.track.application.dto.TrackView;
import com.jeeklee.loft.track.application.service.TrackQueries;
import com.jeeklee.loft.track.application.service.TrackService;
import com.jeeklee.loft.track.domain.exception.TrackErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** {@code /api/uploads/**} and {@code /api/me/uploads}. */
@Slf4j
@RestController
@RequiredArgsConstructor
public class UploadController implements UploadApi {

    private final TrackService trackService;
    private final TrackQueries trackQueries;

    @Override
    public ResponseEntity<UploadResponse> createUpload(
            @CurrentUserId String callerId, MultipartFile file, @Nullable String title, @Nullable MultipartFile cover) {
        try (InputStream mp3 = file.getInputStream();
                InputStream image = cover == null || cover.isEmpty() ? null : cover.getInputStream()) {
            TrackView view = trackService.upload(
                    UploadIds.owner(callerId),
                    mp3,
                    file.getOriginalFilename(),
                    new TrackMeta(title),
                    image == null ? null : new CoverInput(image));
            return ResponseEntity.status(HttpStatus.CREATED).body(response(view));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public MyUploadsResponse listMyUploads(@CurrentUserId String callerId) {
        MyTracks mine = trackQueries.mine(UploadIds.owner(callerId));
        return new MyUploadsResponse(
                mine.items().stream().map(this::response).toList(), mine.usedBytes(), mine.limitBytes());
    }

    @Override
    public UploadResponse updateUpload(@CurrentUserId String callerId, String id, UploadPatchRequest request) {
        return response(
                trackService.update(UploadIds.owner(callerId), UploadIds.parse(id), new TrackMeta(request.title())));
    }

    @Override
    public UploadResponse replaceUploadCover(@CurrentUserId String callerId, String id, MultipartFile cover) {
        try (InputStream image = cover.getInputStream()) {
            return response(
                    trackService.replaceCover(UploadIds.owner(callerId), UploadIds.parse(id), new CoverInput(image)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public ResponseEntity<Void> deleteUpload(@CurrentUserId String callerId, String id) {
        trackService.delete(UploadIds.owner(callerId), UploadIds.parse(id));
        return ResponseEntity.noContent().build();
    }

    /**
     * The response for an upload whose write (if any) has already committed. A cover URL the store cannot sign right
     * now becomes {@code coverUrl: null} for this item (review I2): failing here would report a stored upload as
     * failed (the client retries and uploads twice) or fail a whole list because of one cover. The client asks
     * again later ({@code GET /api/me/uploads}).
     */
    private UploadResponse response(TrackView view) {
        URI coverUrl = null;
        try {
            coverUrl = trackQueries.coverUrl(view).orElse(null);
        } catch (AbstractException e) {
            if (e.errorCode() != TrackErrorCode.STORAGE_UNAVAILABLE) {
                throw e;
            }
            log.warn("Cover URL of upload {} unavailable, answering without it: {}", view.uploadId(), e.getCause());
        }
        return UploadResponse.of(view, coverUrl);
    }
}
