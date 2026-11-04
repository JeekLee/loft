package dev.jeeklee.loft.archfixture.studio.application;

import dev.jeeklee.loft.archfixture.protocol.FixtureMessage;

/** Violation: BCs must not use generated protocol types directly. */
public record StudioUsesProtocol(FixtureMessage message) {}
