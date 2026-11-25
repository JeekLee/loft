package com.jeeklee.loft.moderation.application.dto;

import lombok.NonNull;

/** A nickname: normalized name and 4-digit tag; {@link #display()} = {@code name#tag}. */
public record MemberNickname(@NonNull String name, @NonNull String tag) {

    public String display() {
        return name + "#" + tag;
    }
}
