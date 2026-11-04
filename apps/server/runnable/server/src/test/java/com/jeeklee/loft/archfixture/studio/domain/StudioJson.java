package com.jeeklee.loft.archfixture.studio.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Violation: Jackson annotations on a domain model class. */
public record StudioJson(@JsonProperty("name") String name) {}
