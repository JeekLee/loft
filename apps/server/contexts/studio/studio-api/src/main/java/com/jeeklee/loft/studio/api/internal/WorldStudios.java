package com.jeeklee.loft.studio.api.internal;

import java.util.*;
import org.jspecify.annotations.Nullable;

public interface WorldStudios {
    List<Studio> directory();

    List<Integer> floors();

    Optional<Studio> owned(String owner);

    Admission admit(String studio, String user, String password);

    record Admission(String kind, long lockVersion, int retryAfterMinutes) {}

    record Studio(
            String studioId,
            String kind,
            int floor,
            int slot,
            String name,
            @Nullable String ownerId,
            boolean locked,
            @Nullable String plateColor,
            String doorIntro,
            long doorPhotoVersion,
            String design,
            long lockVersion,
            long announcementsRevision) {}
}
