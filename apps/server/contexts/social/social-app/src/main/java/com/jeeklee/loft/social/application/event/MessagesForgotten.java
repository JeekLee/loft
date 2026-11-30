package com.jeeklee.loft.social.application.event;

import java.util.UUID;

/**
 * Every message of {@code userId}'s conversations was deleted (account deletion, ruling R13). Published inside that
 * transaction, after the deletion and while it still holds the deleted user's message locks: every later send by that
 * user is refused, and a send that was in flight has committed. Consumers holding copies of the messages (inbox
 * previews, ruling R32) drop them in their own durable delivery transaction, fencing later pending sends.
 */
public record MessagesForgotten(UUID userId) {}
