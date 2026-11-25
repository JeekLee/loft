package com.jeeklee.loft.studio.application.dto;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioEventErrorCode;
import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;

public record StudioEventForm(
        @Nullable String title,
        @Nullable String kind,
        @Nullable String description,
        @Nullable String date,
        @Nullable String start,
        @Nullable String end,
        @Nullable Boolean notifyFriends,
        @Nullable String clientId,
        @Nullable Integer version) {
    public StudioEventCommand command(boolean creating) {
        if (title == null
                || kind == null
                || description == null
                || date == null
                || start == null
                || end == null
                || (creating && clientId == null)) throw ExceptionCreator.create(StudioEventErrorCode.INVALID_REQUEST);
        try {
            return new StudioEventCommand(
                    title,
                    StudioEventKind.of(kind),
                    description,
                    LocalDate.parse(date),
                    start,
                    end,
                    Boolean.TRUE.equals(notifyFriends),
                    clientId == null ? new UUID(0, 0) : UUID.fromString(clientId));
        } catch (IllegalArgumentException | DateTimeException e) {
            throw ExceptionCreator.create(StudioEventErrorCode.INVALID_REQUEST, e);
        }
    }

    public int expectedVersion() {
        if (version == null || version < 0) throw ExceptionCreator.create(StudioEventErrorCode.INVALID_REQUEST);
        return version;
    }

    public static int expected(@Nullable Integer version) {
        if (version == null || version < 0) throw ExceptionCreator.create(StudioEventErrorCode.INVALID_REQUEST);
        return version;
    }
}
