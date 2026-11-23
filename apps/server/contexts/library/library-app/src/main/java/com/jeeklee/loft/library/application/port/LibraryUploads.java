package com.jeeklee.loft.library.application.port;

import java.time.Instant;
import java.util.*;

public interface LibraryUploads {
    List<Upload> mine(UUID owner);

    record Upload(UUID id, String title, int durationMs, boolean hasCover, Instant createdAt) {}
}
