package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import java.time.LocalDate;
import java.util.UUID;

public record StudioEventCommand(
        String title,
        StudioEventKind kind,
        String description,
        LocalDate date,
        String start,
        String end,
        boolean notifyFriends,
        UUID clientId) {}
