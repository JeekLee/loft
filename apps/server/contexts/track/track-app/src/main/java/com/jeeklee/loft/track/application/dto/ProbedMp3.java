package com.jeeklee.loft.track.application.dto;

import com.jeeklee.loft.track.application.port.Mp3Probe;
import com.jeeklee.loft.track.domain.model.track.AudioFacts;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * What {@link Mp3Probe} found.
 *
 * @param title ID3 {@code TIT2}, if present and not blank
 * @param artist ID3 {@code TPE1}, if present and not blank
 * @param picture the first ID3 {@code APIC} picture's bytes, if any (format and size are checked by the caller)
 */
public record ProbedMp3(
        @NonNull AudioFacts audio,
        @Nullable String title,
        @Nullable String artist,
        byte @Nullable [] picture) {}
