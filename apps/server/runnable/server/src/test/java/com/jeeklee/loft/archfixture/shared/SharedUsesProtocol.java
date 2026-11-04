package com.jeeklee.loft.archfixture.shared;

import com.jeeklee.loft.archfixture.protocol.FixtureMessage;

/** Violation: {@code shared} must not depend on generated protocol code. */
public record SharedUsesProtocol(FixtureMessage message) {}
