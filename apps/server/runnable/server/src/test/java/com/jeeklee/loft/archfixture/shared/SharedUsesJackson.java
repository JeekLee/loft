package com.jeeklee.loft.archfixture.shared;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Violation: the shared kernel has no Jackson. */
public record SharedUsesJackson(@JsonProperty("value") String value) {}
