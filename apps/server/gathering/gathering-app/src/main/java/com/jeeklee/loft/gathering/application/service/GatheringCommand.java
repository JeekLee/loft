package com.jeeklee.loft.gathering.application.service;

import com.jeeklee.loft.gathering.domain.model.GatheringKind;
import java.time.LocalDate;
import java.util.UUID;

public record GatheringCommand(
        String title,
        GatheringKind kind,
        String description,
        LocalDate date,
        String start,
        String end,
        boolean notifyFriends,
        UUID clientId) {}
