package com.jeeklee.loft.track.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.track.application.dto.MyTracks;
import com.jeeklee.loft.track.application.dto.TrackMedia;
import com.jeeklee.loft.track.application.dto.TrackReadUrl;
import com.jeeklee.loft.track.application.dto.TrackView;
import com.jeeklee.loft.track.application.exception.TrackFileException;
import com.jeeklee.loft.track.application.port.TrackFiles;
import com.jeeklee.loft.track.application.repository.TrackRepository;
import com.jeeklee.loft.track.domain.exception.TrackErrorCode;
import com.jeeklee.loft.track.domain.model.common.MemberId;
import com.jeeklee.loft.track.domain.model.track.TrackId;
import com.jeeklee.loft.track.domain.model.track.TrackLimits;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Reads of the upload library: my uploads, one upload, its media URLs. */
@Service
@RequiredArgsConstructor
public class TrackQueries {

    /** How long a media read URL lives (ruling R8: 1 hour). */
    public static final Duration MEDIA_URL_TTL = Duration.ofHours(1);

    private final TrackRepository trackRepository;
    private final TrackFiles trackFiles;

    /** {@code owner}'s uploads, newest first, and their storage use. */
    public MyTracks mine(MemberId owner) {
        return new MyTracks(
                trackRepository.byOwner(owner).stream().map(TrackView::of).toList(),
                trackRepository.usedBytes(owner),
                TrackLimits.QUOTA_BYTES);
    }

    /** Any upload by id (no owner check: callers decide who may see it). */
    public Optional<TrackView> find(TrackId id) {
        return trackRepository.find(id).map(TrackView::of);
    }

    /**
     * A short-lived read URL of the cover of {@code upload} (from {@link #mine} or {@link #find}; no row is read).
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code UPL-008} the store cannot sign a URL. Callers
     *     answering a request that already changed something (or listing many uploads) should treat that as "no URL"
     *     for this item rather than fail the whole response.
     */
    public Optional<URI> coverUrl(TrackView upload) {
        String key = upload.coverKey();
        return key == null ? Optional.empty() : Optional.of(read(key).uri());
    }

    /**
     * What a player needs (no owner or audience check: playback checks the audience first, ruling R9).
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code UPL-008} the store cannot sign a URL
     */
    public Optional<TrackMedia> media(TrackId id) {
        return trackRepository.find(id).map(upload -> {
            TrackReadUrl audio = read(upload.audioKey());
            Optional<TrackReadUrl> cover = upload.coverKey().map(this::read);
            Instant expiresAt = cover.map(TrackReadUrl::expiresAt)
                    .filter(at -> at.isBefore(audio.expiresAt()))
                    .orElse(audio.expiresAt());
            return new TrackMedia(
                    audio.uri(),
                    cover.map(TrackReadUrl::uri).orElse(null),
                    expiresAt,
                    upload.audio().encoderDelaySamples(),
                    upload.audio().encoderPaddingSamples());
        });
    }

    public Optional<com.jeeklee.loft.track.application.dto.UploadDto> findUpload(String id) {
        return find(new TrackId(id)).map(view -> com.jeeklee.loft.track.application.dto.UploadDto.of(view, null));
    }

    public Optional<TrackMedia> mediaFor(String id) {
        return media(new TrackId(id));
    }

    private TrackReadUrl read(String key) {
        try {
            return trackFiles.readUrl(key, MEDIA_URL_TTL);
        } catch (TrackFileException e) {
            throw ExceptionCreator.create(TrackErrorCode.STORAGE_UNAVAILABLE, e);
        }
    }
}
