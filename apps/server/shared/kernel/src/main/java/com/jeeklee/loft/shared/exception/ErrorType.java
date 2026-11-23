package com.jeeklee.loft.shared.exception;

/** HTTP-level category of an error; decides the exception subclass and the response status. */
public enum ErrorType {
    BAD_REQUEST(400),
    UNAUTHORIZED(401),
    FORBIDDEN(403),
    NOT_FOUND(404),
    CONFLICT(409),
    /** The request body is larger than the endpoint accepts (e.g. an mp3 over 20 MB, {@code UPL-002}). */
    PAYLOAD_TOO_LARGE(413),
    /** Rate limited: the caller tried too often and must wait (e.g. {@code STU-004}, the HTTP rate limits' {@code COM-429}). */
    TOO_MANY_REQUESTS(429),
    INTERNAL(500),
    /**
     * An outside service the request needs (an external API, object storage) could not be reached; the client may
     * retry (e.g. {@code PLY-015} SoundCloud metadata, {@code UPL-008} upload storage).
     */
    SERVICE_UNAVAILABLE(503);

    private final int status;

    ErrorType(int status) {
        this.status = status;
    }

    public int status() {
        return status;
    }
}
