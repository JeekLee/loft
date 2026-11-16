package com.jeeklee.loft.message.api;

/**
 * The M22 messages flag (ruling R4, parallel rule 11). While {@value #PROPERTY} is not {@code true} (the
 * {@code application.yml} default; the LAUNCH commit turns it on) the message controllers are not created, so every
 * message endpoint answers like an unknown path (404 once logged in), and the realtime adapter drops every
 * {@code MessagesChanged}. dev, e2e, the ITs and vitest turn it on. Tables, the purge and the account-deletion cleanup
 * run either way.
 */
public final class MessageFeature {
    public static final String PROPERTY = "loft.features.messages";

    private MessageFeature() {}
}
