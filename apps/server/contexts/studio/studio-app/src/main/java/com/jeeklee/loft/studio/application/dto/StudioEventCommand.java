package com.jeeklee.loft.studio.application.dto;

import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import java.time.LocalDate;
import java.util.UUID;
import lombok.NonNull;

public record StudioEventCommand(
        @NonNull String title,
        @NonNull StudioEventKind kind,
        @NonNull String description,
        @NonNull LocalDate date,
        @NonNull String start,
        @NonNull String end,
        boolean notifyFriends,
        @NonNull UUID clientId) {}
