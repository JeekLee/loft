package com.jeeklee.loft.studio.api.request;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.dto.StudioEventCommand;
import com.jeeklee.loft.studio.domain.exception.StudioEventErrorCode;
import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;

public final class StudioEventRequests {
    private StudioEventRequests() {}

    @Schema(name = "GatheringForm")
    public record Form(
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
                    || (creating && clientId == null))
                throw ExceptionCreator.create(StudioEventErrorCode.INVALID_REQUEST);
            try {
                return new StudioEventCommand(
                        title,
                        StudioEventKind.valueOf(kind),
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
    }

    @Schema(name = "GatheringVersion")
    public record Version(@Nullable Integer version) {
        public int expected() {
            if (version == null || version < 0) throw ExceptionCreator.create(StudioEventErrorCode.INVALID_REQUEST);
            return version;
        }
    }
}
