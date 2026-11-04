package com.jeeklee.loft.upload.api;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.upload.api.request.UploadPatchRequest;
import com.jeeklee.loft.upload.api.response.MyUploadsResponse;
import com.jeeklee.loft.upload.api.response.UploadLyricsResponse;
import com.jeeklee.loft.upload.api.response.UploadResponse;
import com.jeeklee.loft.upload.application.service.CoverInput;
import com.jeeklee.loft.upload.application.service.MyUploads;
import com.jeeklee.loft.upload.application.service.UploadLyrics;
import com.jeeklee.loft.upload.application.service.UploadMeta;
import com.jeeklee.loft.upload.application.service.UploadQueries;
import com.jeeklee.loft.upload.application.service.UploadService;
import com.jeeklee.loft.upload.application.service.UploadView;
import com.jeeklee.loft.upload.domain.exception.UploadErrorCode;
import com.jeeklee.loft.upload.domain.model.LyricsKind;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.security.Principal;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** {@code /api/uploads/**} and {@code /api/me/uploads}. */
@Slf4j
@RestController
@ConditionalOnProperty(name = UploadFeature.PROPERTY, havingValue = "true")
public class UploadController implements UploadApi {

    private final UploadService uploads;
    private final UploadQueries queries;

    public UploadController(UploadService uploads, UploadQueries queries) {
        this.uploads = uploads;
        this.queries = queries;
    }

    @Override
    public ResponseEntity<UploadResponse> createUpload(
            Principal principal,
            MultipartFile file,
            @Nullable String title,
            @Nullable String lyrics,
            @Nullable LyricsKind lyricsKind,
            @Nullable MultipartFile cover) {
        try (InputStream mp3 = file.getInputStream();
                InputStream image = cover == null || cover.isEmpty() ? null : cover.getInputStream()) {
            UploadView view = uploads.upload(
                    UploadIds.owner(principal),
                    mp3,
                    file.getOriginalFilename(),
                    new UploadMeta(title, lyrics, lyricsKind),
                    image == null ? null : new CoverInput(image));
            return ResponseEntity.status(HttpStatus.CREATED).body(response(view));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public MyUploadsResponse listMyUploads(Principal principal) {
        MyUploads mine = queries.mine(UploadIds.owner(principal));
        return new MyUploadsResponse(
                mine.items().stream().map(this::response).toList(), mine.usedBytes(), mine.limitBytes());
    }

    @Override
    public UploadResponse updateUpload(Principal principal, String id, UploadPatchRequest request) {
        return response(uploads.update(
                UploadIds.owner(principal),
                UploadIds.parse(id),
                new UploadMeta(request.title(), request.lyrics(), request.lyricsKind())));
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

    @Override
    public UploadLyricsResponse getUploadLyrics(Principal principal, String id) {
        UploadLyrics lyrics = queries.lyrics(UploadIds.owner(principal), UploadIds.parse(id));
        return new UploadLyricsResponse(lyrics.lyrics(), lyrics.lyricsKind());
    }

    /**
     * The response for an upload whose write (if any) has already committed. A cover URL the store cannot sign right
     * now becomes {@code coverUrl: null} for this item (review I2): failing here would report a stored upload as
     * failed (the client retries and uploads twice) or fail a whole list because of one cover. The client asks
     * again later ({@code GET /api/me/uploads}).
     */
    private UploadResponse response(UploadView view) {
        URI coverUrl = null;
        try {
            coverUrl = queries.coverUrl(view).orElse(null);
        } catch (AbstractException e) {
            if (e.errorCode() != UploadErrorCode.STORAGE_UNAVAILABLE) {
                throw e;
            }
            log.warn("Cover URL of upload {} unavailable, answering without it: {}", view.uploadId(), e.getCause());
        }
        return UploadResponse.of(view, coverUrl);
    }
}
