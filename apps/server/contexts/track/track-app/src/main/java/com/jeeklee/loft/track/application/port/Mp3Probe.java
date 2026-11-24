package com.jeeklee.loft.track.application.port;

import com.jeeklee.loft.track.application.dto.ProbedMp3;
import java.nio.file.Path;

/** Reads an uploaded file as an mp3: frames (validity, length, LAME tag) and ID3 tags. */
public interface Mp3Probe {

    /**
     * Checks and reads {@code file}.
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code UPL-001} when the file is not MPEG audio
     *     layer III (no run of valid frame headers after an optional ID3v2 tag)
     */
    ProbedMp3 probe(Path file);
}
