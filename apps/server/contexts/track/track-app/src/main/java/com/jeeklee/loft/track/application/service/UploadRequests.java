package com.jeeklee.loft.track.application.service;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.track.application.dto.*;
import com.jeeklee.loft.track.domain.exception.TrackErrorCode;
import java.io.InputStream;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UploadRequests {
    private static final System.Logger LOG = System.getLogger(UploadRequests.class.getName());
    private final TrackService trackService;
    private final TrackQueries trackQueries;

    public UploadDto upload(
            String callerId, InputStream mp3, @Nullable String filename, TrackMeta meta, @Nullable CoverInput cover) {
        return response(trackService.upload(UploadIds.owner(callerId), mp3, filename, meta, cover));
    }

    public MyUploadsDto mine(String callerId) {
        MyTracks mine = trackQueries.mine(UploadIds.owner(callerId));
        return new MyUploadsDto(
                mine.items().stream().map(this::response).toList(), mine.usedBytes(), mine.limitBytes());
    }

    public UploadDto update(String callerId, String id, TrackMeta meta) {
        return response(trackService.update(UploadIds.owner(callerId), UploadIds.parse(id), meta));
    }

    public UploadDto replaceCover(String callerId, String id, CoverInput cover) {
        return response(trackService.replaceCover(UploadIds.owner(callerId), UploadIds.parse(id), cover));
    }

    public void delete(String callerId, String id) {
        trackService.delete(UploadIds.owner(callerId), UploadIds.parse(id));
    }
    // A committed upload remains successful if signing a cover URL is temporarily unavailable.
    private UploadDto response(TrackView view) {
        URI coverUrl = null;
        try {
            coverUrl = trackQueries.coverUrl(view).orElse(null);
        } catch (AbstractException e) {
            if (e.errorCode() != TrackErrorCode.STORAGE_UNAVAILABLE) throw e;
            LOG.log(
                    System.Logger.Level.WARNING,
                    "Cover URL of upload {0} unavailable, answering without it: {1}",
                    view.uploadId(),
                    e.getCause());
        }
        return UploadDto.of(view, coverUrl);
    }
}
