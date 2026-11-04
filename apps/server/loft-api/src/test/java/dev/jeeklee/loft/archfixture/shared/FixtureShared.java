package dev.jeeklee.loft.archfixture.shared;

/** Shared kernel type: plain JDK only, every bounded context may use it. */
public record FixtureShared(String value) {}
