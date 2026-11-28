package com.jeeklee.loft.studio.api.internal;

public interface StudioBanAccess {
    java.time.Instant banMember(String studio, String user, int minutes);
}
