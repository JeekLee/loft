package com.jeeklee.loft.voice.application.dto;

import lombok.NonNull;

/**
 * What a client needs to join the voice room.
 *
 * @param token a LiveKit access token (JWT) — a bearer credential, kept out of {@link #toString()}
 * @param url the LiveKit URL the client connects to ({@code wss://…}), from configuration so the web build has none
 */
public record VoiceToken(@NonNull String token, @NonNull String url) {

    @Override
    public String toString() {
        return "VoiceToken[token=***, url=" + url + "]";
    }
}
