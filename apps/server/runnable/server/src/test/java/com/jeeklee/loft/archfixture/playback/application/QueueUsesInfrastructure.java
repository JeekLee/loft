package com.jeeklee.loft.archfixture.playback.application;

import com.jeeklee.loft.archfixture.playback.infrastructure.QueueRow;

/** Violation: an application class depends on its infrastructure adapter. */
public record QueueUsesInfrastructure(QueueRow row) {}
