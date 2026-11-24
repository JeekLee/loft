package com.jeeklee.loft.track.application.dto;

import com.jeeklee.loft.track.application.port.Mp3Probe;
import com.jeeklee.loft.track.domain.model.track.AudioFacts;
import java.util.Objects;
import java.util.Optional;

/**
 * What {@link Mp3Probe} found.
 *
 * @param title ID3 {@code TIT2}, if present and not blank
 * @param artist ID3 {@code TPE1}, if present and not blank
 * @param picture the first ID3 {@code APIC} picture's bytes, if any (format and size are checked by the caller)
 */
public record ProbedMp3(AudioFacts audio, Optional<String> title, Optional<String> artist, Optional<byte[]> picture) {

    public ProbedMp3 {
        Objects.requireNonNull(audio, "audio");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(artist, "artist");
        Objects.requireNonNull(picture, "picture");
    }
}
