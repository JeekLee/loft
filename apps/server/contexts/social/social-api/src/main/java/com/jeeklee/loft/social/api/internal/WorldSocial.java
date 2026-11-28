package com.jeeklee.loft.social.api.internal;

import java.util.Set;
import org.jspecify.annotations.Nullable;

public interface WorldSocial {
    Set<String> blockedBy(String user);

    Visit visit(String user, String friend);

    record Visit(
            @Nullable String studioId,
            @Nullable String refusalCode,
            @Nullable String refusalMessage,
            @Nullable String refusalType) {}
}
