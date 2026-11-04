package com.jeeklee.loft.upload.application.port;

/** The object store could not do what was asked (unreachable, refused, I/O). The use cases answer {@code UPL-008}. */
public class ObjectStoreException extends RuntimeException {

    public ObjectStoreException(String message, Throwable cause) {
        super(message, cause);
    }

    public ObjectStoreException(String message) {
        super(message);
    }
}
