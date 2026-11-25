package com.jeeklee.loft.studio.application.dto;

import lombok.NonNull;

/** How a member is shown to an admin: their nickname name and four-digit tag ({@code 루나#0427}). */
public record MemberName(@NonNull String name, @NonNull String tag) {}
