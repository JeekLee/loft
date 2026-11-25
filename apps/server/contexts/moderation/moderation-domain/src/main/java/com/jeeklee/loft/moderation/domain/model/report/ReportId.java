package com.jeeklee.loft.moderation.domain.model.report;

import com.jeeklee.loft.shared.id.Uuids;
import java.util.UUID;
import lombok.NonNull;

/** Identity of a {@link Report}: a UUID v7 (time-ordered) in lowercase canonical form; a string in JSON. */
public record ReportId(@NonNull String value) {

    public ReportId {
        value = Uuids.canonical(value, "ReportId");
    }

    public static ReportId of(UUID uuid) {
        return new ReportId(uuid.toString());
    }

    public UUID uuid() {
        return UUID.fromString(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
