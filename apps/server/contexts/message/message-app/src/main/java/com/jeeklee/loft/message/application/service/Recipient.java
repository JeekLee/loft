package com.jeeklee.loft.message.application.service;

import org.jspecify.annotations.Nullable;

/**
 * A person I may write to, before any conversation exists (ruling R33): the counterpart plus ruling R7 for me → them
 * right now, the per-minute rate aside (the same computation as {@link ConversationSummary#canSend()}). "They blocked
 * me" stays MSG-004, indistinguishable from "receives from nobody".
 */
public record Recipient(
        Counterpart counterpart, boolean canSend, @Nullable String refusal) {}
