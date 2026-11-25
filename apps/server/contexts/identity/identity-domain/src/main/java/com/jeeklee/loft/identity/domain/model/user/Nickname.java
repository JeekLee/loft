package com.jeeklee.loft.identity.domain.model.user;

import lombok.NonNull;

/** A user's nickname, shown as {@code name#tag}. */
public record Nickname(@NonNull NicknameName name, @NonNull NicknameTag tag) {

    public String display() {
        return name.value() + "#" + tag.value();
    }
}
