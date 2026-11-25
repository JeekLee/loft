package com.jeeklee.loft.notification.domain.model.common;

import java.util.UUID;
import lombok.NonNull;

/** Notification's reference to an identity user, without a cross-BC aggregate reference. */
public record UserId(@NonNull UUID value) {}
