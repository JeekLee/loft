package com.jeeklee.loft.studio.application.port;

public interface DoorPhotoStore {
    /** Begin a recoverable write in the caller transaction; confirm after saving its studio reference. */
    void put(String key, byte[] png);

    byte[] read(String key);

    /** Enqueue inside the same transaction as removing the old reference. */
    void delete(String key);

    /** Commit the new reference and complete its recovery intent atomically. */
    void confirm(String key);

    /** Independent, best-effort rollback cleanup; a durable recovery intent covers enqueue failures. */
    void discard(String key);
}
