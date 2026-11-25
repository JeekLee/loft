package com.jeeklee.loft.track.api.controller;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.track.api.api.UploadApi;
import com.jeeklee.loft.track.api.request.UploadPatchRequest;
import com.jeeklee.loft.track.api.response.MyUploadsResponse;
import com.jeeklee.loft.track.api.response.UploadResponse;
import com.jeeklee.loft.track.application.dto.CoverInput;
import com.jeeklee.loft.track.application.dto.TrackMeta;
import com.jeeklee.loft.track.application.dto.UploadDto;
import com.jeeklee.loft.track.application.service.UploadRequests;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** {@code /api/uploads/**} and {@code /api/me/uploads}. */
@RestController
@RequiredArgsConstructor
public class UploadController implements UploadApi {

    private final UploadRequests uploadRequests;

    @Override
    public ResponseEntity<UploadResponse> createUpload(
            @CurrentUserId String callerId, MultipartFile file, @Nullable String title, @Nullable MultipartFile cover) {
        try (InputStream mp3 = file.getInputStream();
                InputStream image = cover == null || cover.isEmpty() ? null : cover.getInputStream()) {
            var view = uploadRequests.upload(
                    callerId,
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
        var mine = uploadRequests.mine(callerId);
        return new MyUploadsResponse(
                mine.items().stream().map(this::response).toList(), mine.usedBytes(), mine.limitBytes());
    }

    @Override
    public UploadResponse updateUpload(@CurrentUserId String callerId, String id, UploadPatchRequest request) {
        return response(uploadRequests.update(callerId, id, new TrackMeta(request.title())));
    }

    @Override
    public UploadResponse replaceUploadCover(@CurrentUserId String callerId, String id, MultipartFile cover) {
        try (InputStream image = cover.getInputStream()) {
            return response(uploadRequests.replaceCover(callerId, id, new CoverInput(image)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public ResponseEntity<Void> deleteUpload(@CurrentUserId String callerId, String id) {
        uploadRequests.delete(callerId, id);
        return ResponseEntity.noContent().build();
    }

    private UploadResponse response(UploadDto view) {
        return UploadResponse.of(view);
    }
}
