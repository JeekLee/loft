package com.jeeklee.loft.identity.application.exception;

import com.jeeklee.loft.identity.application.repository.UserRepository;

/**
 * Signal from {@link UserRepository#save} that another user holds the same (nickname key, tag) — a race between
 * reading the taken tags and saving. Adapters translate the unique-constraint violation into this; the nickname
 * use case retries once and never lets it reach the client.
 */
public class NicknameAlreadyTakenException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public NicknameAlreadyTakenException() {
        super("nickname (key, tag) already taken");
    }

    public NicknameAlreadyTakenException(Throwable cause) {
        super("nickname (key, tag) already taken", cause);
    }
}
