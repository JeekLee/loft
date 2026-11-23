package com.jeeklee.loft.gathering.api;

import com.jeeklee.loft.gathering.application.service.GatheringCommand;
import com.jeeklee.loft.gathering.domain.exception.GatheringErrorCode;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringKind;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;

public final class GatheringRequests {
    private GatheringRequests() {}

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
        GatheringCommand command(boolean creating) {
            if (title == null
                    || kind == null
                    || description == null
                    || date == null
                    || start == null
                    || end == null
                    || (creating && clientId == null))
                throw ExceptionCreator.create(GatheringErrorCode.INVALID_REQUEST);
            try {
                return new GatheringCommand(
                        title,
                        GatheringKind.valueOf(kind),
                        description,
                        LocalDate.parse(date),
                        start,
                        end,
                        Boolean.TRUE.equals(notifyFriends),
                        clientId == null ? new UUID(0, 0) : UUID.fromString(clientId));
            } catch (IllegalArgumentException | DateTimeException e) {
                throw ExceptionCreator.create(GatheringErrorCode.INVALID_REQUEST, e);
            }
        }

        int expectedVersion() {
            if (version == null || version < 0) throw ExceptionCreator.create(GatheringErrorCode.INVALID_REQUEST);
            return version;
        }
    }

    @Schema(name = "GatheringVersion")
    public record Version(@Nullable Integer version) {
        int expected() {
            if (version == null || version < 0) throw ExceptionCreator.create(GatheringErrorCode.INVALID_REQUEST);
            return version;
        }
    }
}
