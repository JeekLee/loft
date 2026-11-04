package com.jeeklee.loft.moderation.application.port;

/** A nickname: normalized name and 4-digit tag; {@link #display()} = {@code name#tag}. */
public record MemberNickname(String name, String tag) {

    public String display() {
        return name + "#" + tag;
    }
}
