package com.jeeklee.loft.studio.application.port;

public interface StudioAnnouncementPushes {
    void changed(String studioId);

    void flush();
}
