package com.jeeklee.loft.studio.application.port;

public interface DoorPhotoStore {
    void put(String key, byte[] png);

    byte[] read(String key);

    void delete(String key);
}
