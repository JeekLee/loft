package com.jeeklee.loft.identity.domain.model.user;

/** A user's nickname, shown as {@code name#tag}. */
public record Nickname(NicknameName name, NicknameTag tag) {

    public String display() {
        return name.value() + "#" + tag.value();
    }
}
