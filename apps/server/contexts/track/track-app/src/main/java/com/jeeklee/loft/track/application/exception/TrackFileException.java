package com.jeeklee.loft.track.application.exception;

/** The object store could not do what was asked (unreachable, refused, I/O). The use cases answer {@code UPL-008}. */
public class TrackFileException extends RuntimeException {

    public TrackFileException(String message, Throwable cause) {
        super(message, cause);
    }

    public TrackFileException(String message) {
        super(message);
    }
}
