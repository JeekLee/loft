package com.jeeklee.loft.shared.lock;

/** Stable PostgreSQL advisory-lock namespaces (ADR-0038). */
public enum LockNamespace {
    UPLOAD_OWNER("upload-owner"),
    SOCIAL("social"),
    BLOCK("block"),
    MESSAGE_USER("message-user"),
    NOTIFICATION_USER("notification-user"),
    STUDIO_EVENT("studio-event");

    private final String value;

    LockNamespace(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }
}
