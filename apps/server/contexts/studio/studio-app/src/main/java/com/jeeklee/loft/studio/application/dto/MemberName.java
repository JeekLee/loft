package com.jeeklee.loft.studio.application.dto;

import java.util.Objects;

/** How a member is shown to an admin: their nickname name and four-digit tag ({@code 루나#0427}). */
public record MemberName(String name, String tag) {

    public MemberName {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(tag, "tag");
    }
}
