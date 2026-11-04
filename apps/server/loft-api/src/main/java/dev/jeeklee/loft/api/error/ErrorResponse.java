package dev.jeeklee.loft.api.error;

/** Unified error body: {@code {"code", "message", "timestamp"}}, timestamp ISO-8601 UTC. */
public record ErrorResponse(String code, String message, String timestamp) {}
