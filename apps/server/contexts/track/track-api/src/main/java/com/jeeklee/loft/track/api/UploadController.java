package com.jeeklee.loft.track.api;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.track.api.request.UploadPatchRequest;
import com.jeeklee.loft.track.api.response.MyUploadsResponse;
import com.jeeklee.loft.track.api.response.UploadResponse;
import com.jeeklee.loft.track.application.service.CoverInput;
import com.jeeklee.loft.track.application.service.MyTracks;
import com.jeeklee.loft.track.application.service.TrackMeta;
import com.jeeklee.loft.track.application.service.TrackQueries;
import com.jeeklee.loft.track.application.service.TrackService;
import com.jeeklee.loft.track.application.service.TrackView;
import com.jeeklee.loft.track.domain.exception.TrackErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.security.Principal;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** {@code /api/uploads/**} and {@code /api/me/uploads}. */
// Preserve the production logger category across the BC package rename (ADR-0039).
@Slf4j(topic = "com.jeeklee.loft.library.api.UploadController")
@RestController
public class UploadController implements UploadApi {

    private final TrackService uploads;
    private final TrackQueries queries;

    public UploadController(TrackService uploads, TrackQueries queries) {
        this.uploads = uploads;
        this.queries = queries;
    }

    @Override
    public ResponseEntity<UploadResponse> createUpload(
            Principal principal, MultipartFile file, @Nullable String title, @Nullable MultipartFile cover) {
        try (InputStream mp3 = file.getInputStream();
                InputStream image = cover == null || cover.isEmpty() ? null : cover.getInputStream()) {
            TrackView view = uploads.upload(
                    UploadIds.owner(principal),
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
    public MyUploadsResponse listMyUploads(Principal principal) {
        MyTracks mine = queries.mine(UploadIds.owner(principal));
        return new MyUploadsResponse(
                mine.items().stream().map(this::response).toList(), mine.usedBytes(), mine.limitBytes());
    }

    @Override
    public UploadResponse updateUpload(Principal principal, String id, UploadPatchRequest request) {
        return response(
                uploads.update(UploadIds.owner(principal), UploadIds.parse(id), new TrackMeta(request.title())));
    }

    @Override
    public UploadResponse replaceUploadCover(Principal principal, String id, MultipartFile cover) {
        try (InputStream image = cover.getInputStream()) {
            return response(
                    uploads.replaceCover(UploadIds.owner(principal), UploadIds.parse(id), new CoverInput(image)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public ResponseEntity<Void> deleteUpload(Principal principal, String id) {
        uploads.delete(UploadIds.owner(principal), UploadIds.parse(id));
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
            coverUrl = queries.coverUrl(view).orElse(null);
        } catch (AbstractException e) {
            if (e.errorCode() != TrackErrorCode.STORAGE_UNAVAILABLE) {
                throw e;
            }
            log.warn("Cover URL of upload {} unavailable, answering without it: {}", view.uploadId(), e.getCause());
        }
        return UploadResponse.of(view, coverUrl);
    }
}
